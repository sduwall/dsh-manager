-- =====================================================================
-- 工作台（workspace）目录 + 独立权限
--
-- 【背景】
--   配方（tbl_recipe）解决的是「装哪些包」；工作台（tbl_workspace）解决的是
--   「以什么身份运行」。一个工作台归属一个 dsh profile，共享该 profile 的
--   node_modules（依赖不重复安装，比 profile 更轻量），但通过三处 dsh 原生
--   能力实现与同 profile 下其它工作台的隔离：
--     1. 插件启用：cordis patch 层按插件 id 置 disabled 裁剪
--        （EntryOptions.disabled 是一等字段，patch 可叠加 --patch 传入）
--     2. 技能可见：dsh-skill-filesystem 的 customSkillDirs 指向工作台目录，
--        并置 includeDefaultRoots=false 关掉 ~/.dsh/skills 默认根
--     3. 会话隔离：dsh-session-persistence-jsonl 的 root 指向工作台目录
--
-- 【幂等铁律】
--   本脚本必须能连跑 N 次：建表用 CREATE TABLE IF NOT EXISTS，
--   种子一律 INSERT IGNORE，绝不覆盖运营已在管控端改过的内容。
--
-- 【存量库执行】
--   手工建库环境执行本脚本；全新环境由 all_tables.sql + dsh-oidc-sso 的
--   db/schema.sql 覆盖，无需再跑。
-- =====================================================================

CREATE TABLE IF NOT EXISTS `tbl_workspace` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `workspace_code` varchar(64) NOT NULL COMMENT '工作台唯一码，如 wall-voice-review',
  `profile_code` varchar(64) NOT NULL COMMENT '归属的 dsh profile 名，工作台共享其 node_modules',
  `title_zh` varchar(128) NOT NULL COMMENT '中文标题',
  `title_en` varchar(128) NOT NULL COMMENT '英文标题',
  `desc_zh` varchar(512) DEFAULT '' COMMENT '中文描述',
  `desc_en` varchar(512) DEFAULT '' COMMENT '英文描述',
  `plugin_ids_json` text NOT NULL COMMENT '启用的 cordis 插件 id 白名单 JSON 数组；空数组表示不裁剪（全量启用）',
  `skills_json` text NOT NULL COMMENT '该工作台可见的技能目录名 JSON 数组；空数组表示使用默认技能根',
  `sort_order` int(11) NOT NULL DEFAULT '0' COMMENT '展示顺序，越小越靠前',
  `status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1=上架 0=下架',
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_workspace_code` (`workspace_code`),
  KEY `idx_profile_code` (`profile_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端工作台目录（管控端维护，客户端只读上架项）';

-- ---------------------------------------------------------------------
-- 种子工作台：与既有配方一一对应（配方负责「装什么包」，工作台负责「以什么身份跑」）
-- plugin_ids_json 留空数组 = 不裁剪插件（全量启用父 profile 的插件），
-- 客户端后续可在管控端按场景逐步收紧白名单。
--
-- 【profile 映射刻意演示 N:1】
--   一个 profile 下可挂**多个**工作台（tbl_workspace 唯一键只有
--   workspace_code，profile_code 只是普通索引），但客户端同一时刻
--   只能启用一个（切换时需确认会连带切 profile）。
--   因此这里让 wall-web 与 wall-voice-review 同属 wall profile，
--   wall-agent-team 单独用 wall-agent-team profile，形成对照。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `tbl_workspace`
  (`workspace_code`, `profile_code`, `title_zh`, `title_en`, `desc_zh`, `desc_en`,
   `plugin_ids_json`, `skills_json`, `sort_order`, `status`, `create_time`, `update_time`)
VALUES
  ('wall-web',          'wall',          '网页工作台',   'Web Workbench',
   '面向网页端的通用工作台，与语音审阅共用 wall profile 的依赖，插件与技能彼此隔离。',
   'General web workbench sharing the wall profile dependencies with Voice Review; plugins and skills stay isolated.',
   '[]', '[]', 10, 1, NOW(), NOW()),
  ('wall-agent-team',   'wall-agent-team',   '智能体团队',   'Agent Team',
   '多智能体协作场景工作台，独占 wall-agent-team profile，技能与会话与其它工作台隔离。',
   'Multi-agent collaboration workbench on its own wall-agent-team profile, with isolated skills and sessions.',
   '[]', '[]', 20, 1, NOW(), NOW()),
  ('wall-voice-review', 'wall',          '语音审阅',     'Voice Review',
   '语音审阅场景工作台，与网页工作台共用 wall profile 的依赖，但启用插件、可见技能与会话存储各自独立。',
   'Voice review workbench sharing the wall profile dependencies with Web Workbench, but with its own plugins, skills and session store.',
   '[]', '[]', 30, 1, NOW(), NOW()),
  ('wall-acp',          'wall-acp',          'ACP 工作台',   'ACP Workbench',
   'ACP 协议接入场景工作台。',
   'ACP protocol oriented workbench.',
   '[]', '[]', 40, 1, NOW(), NOW());

-- ---------------------------------------------------------------------
-- 独立权限：workspace:manage（不并入 recipe:manage，粒度独立）
-- ---------------------------------------------------------------------
INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('WORKSPACE_MANAGER', '工作台管理员', '可在管控端维护工作台目录（归属 profile、插件白名单、技能集、上下架）', 1);

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('workspace:manage', '工作台管理', '维护工作台目录；无此权限客户端仍可拉取上架工作台');

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT 'WORKSPACE_MANAGER', 'workspace:manage'
  FROM DUAL
 WHERE EXISTS (SELECT 1 FROM `tbl_oidc_permission` WHERE `permission_code` = 'workspace:manage')
   AND NOT EXISTS (
     SELECT 1 FROM `tbl_oidc_role_permission`
      WHERE `role_code` = 'WORKSPACE_MANAGER' AND `permission_code` = 'workspace:manage');

-- 管理员默认具备工作台管理角色；已是成员的 INSERT IGNORE 无副作用
INSERT IGNORE INTO `tbl_oidc_user_role` (`sub`, `role_code`)
SELECT ur.`sub`, 'WORKSPACE_MANAGER'
  FROM `tbl_oidc_user_role` ur
 WHERE ur.`role_code` = 'ADMIN'
   AND EXISTS (SELECT 1 FROM `tbl_oidc_role` WHERE `role_code` = 'WORKSPACE_MANAGER');

-- ---------------------------------------------------------------------
-- 复核
-- ---------------------------------------------------------------------
SELECT `workspace_code`, `profile_code`, `sort_order`, `status` FROM `tbl_workspace` ORDER BY `sort_order`;
