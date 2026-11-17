-- 配方市场管控化改造（MySQL 5.7 / utf8mb4，幂等可重复执行）
--
-- 口径：
--   1. 新建 tbl_recipe：客户端「配方广场」从前端硬编码改为管控端配置、客户端拉取。
--      一个配方 = 建议 profile 名 + N 个包（bundles_json）+ 中英双语文案。
--   2. 客户端只读上架项：GET /api/v1/capability/recipe/list（走 cloud_capability_get 白名单）。
--      管控端维护接口：/api/v1/recipe/*，需 recipe:manage 权限且仅管控端 client 可调用。
--   3. 新增权限点 recipe:manage + 内置角色 RECIPE_MANAGER；管理员默认补授该角色。
--   4. 种子配方：把前端原来写死的 4 条配方迁入，INSERT IGNORE 只补缺失行，绝不覆盖运营改动。
--
-- 手工执行本脚本可立即生效，无需重启；全新环境由 all_tables.sql + IdP schema.sql 覆盖。

-- ---------------------------------------------------------------------------
-- 1. 配方目录表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_recipe` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `recipe_code` varchar(64) NOT NULL COMMENT '配方唯一码，如 web-workbench',
  `title_zh` varchar(128) NOT NULL COMMENT '中文标题',
  `title_en` varchar(128) NOT NULL COMMENT '英文标题',
  `desc_zh` varchar(512) DEFAULT '' COMMENT '中文描述',
  `desc_en` varchar(512) DEFAULT '' COMMENT '英文描述',
  `suggested_profile` varchar(64) NOT NULL COMMENT '建议的 dsh profile 名（导入时可改）',
  `bundles_json` text NOT NULL COMMENT '包规格 JSON 数组字符串',
  `sort_order` int(11) NOT NULL DEFAULT '0' COMMENT '展示顺序，越小越靠前',
  `status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1=上架 0=下架',
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_recipe_code` (`recipe_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端配方广场目录（管控端维护，客户端只读上架项）';

-- 种子配方（原前端 RECIPES 硬编码的 4 条）。版本钉 0.2.0-rc.2 的原因见原前端注释：
-- 不钉版本会解析到 latest，与 dsh 0.2 的 peerDependencies 不兼容而被拒绝安装。
INSERT IGNORE INTO `tbl_recipe`
  (`recipe_code`, `title_zh`, `title_en`, `desc_zh`, `desc_en`, `suggested_profile`, `bundles_json`, `sort_order`, `status`, `create_time`, `update_time`)
VALUES
('web-workbench', '默认 Web 工作台', 'Default Web Workbench',
 '标准网页版工作台：基础运行时 + Web 应用，开箱即用。',
 'The standard web workbench: base runtime plus the web app, ready to use.',
 'wall-web',
 JSON_ARRAY('@deepseek-ai/dsh-base@0.2.0-rc.2', '@deepseek-ai/dsh-web-app@0.2.0-rc.2'),
 10, 1, NOW(), NOW()),
('agent-team', '智能体团队', 'Agent Team',
 '在 Web 工作台基础上加入智能体团队编排与定时任务能力。',
 'Adds agent-team orchestration and scheduled tasks on top of the web workbench.',
 'wall-agent-team',
 JSON_ARRAY('@deepseek-ai/dsh-base@0.2.0-rc.2', '@deepseek-ai/dsh-web-app@0.2.0-rc.2',
            '@deepseek-ai/dsh-experimental-agent-team-profile@0.2.0-rc.2', '@deepseek-ai/dsh-experimental-schedule-bundle@0.2.0-rc.2'),
 20, 1, NOW(), NOW()),
('voice-review', '语音输入 + 自动审阅', 'Voice Input + Auto Review',
 '加入语音输入与对话自动审阅实验能力。',
 'Adds experimental voice input and automatic conversation review.',
 'wall-voice-review',
 JSON_ARRAY('@deepseek-ai/dsh-base@0.2.0-rc.2', '@deepseek-ai/dsh-web-app@0.2.0-rc.2',
            '@deepseek-ai/dsh-experimental-voice-input-bundle@0.2.0-rc.2', '@deepseek-ai/dsh-experimental-auto-review@0.2.0-rc.2'),
 30, 1, NOW(), NOW()),
('acp', 'ACP 协议工作台', 'ACP Protocol Workbench',
 '面向 Agent Client Protocol 的轻量工作台。',
 'A lightweight workbench for the Agent Client Protocol.',
 'wall-acp',
 JSON_ARRAY('@deepseek-ai/dsh-base@0.2.0-rc.2', '@deepseek-ai/dsh-acp-app@0.2.0-rc.2'),
 40, 1, NOW(), NOW());

-- ---------------------------------------------------------------------------
-- 2. 权限点 + 内置角色 + 管理员补授
-- ---------------------------------------------------------------------------
INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('RECIPE_MANAGER', '配方管理员', '可在管控端维护客户端配方广场的配方目录', 1);

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('recipe:manage', '配方市场管理', '进入配方管理菜单并维护客户端配方广场目录');

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT 'RECIPE_MANAGER', `permission_code` FROM `tbl_oidc_permission`
WHERE `permission_code` = 'recipe:manage';

-- 管理员默认具备配方管理角色；已是成员的 INSERT IGNORE 无副作用
INSERT IGNORE INTO `tbl_oidc_user_role` (`sub`, `role_code`)
SELECT admin_subs.`sub`, 'RECIPE_MANAGER'
FROM (SELECT `sub` FROM `tbl_oidc_user_role` WHERE `role_code` = 'ADMIN') admin_subs;

-- ---------------------------------------------------------------------------
-- 3. 复核
-- ---------------------------------------------------------------------------
SELECT `recipe_code`, `title_zh`, `sort_order`, `status` FROM `tbl_recipe` ORDER BY `sort_order`;
SELECT r.`role_code`, r.`role_name`, rp.`permission_code`
FROM `tbl_oidc_role_permission` rp
JOIN `tbl_oidc_role` r ON r.`role_code` = rp.`role_code`
WHERE rp.`permission_code` = 'recipe:manage';
