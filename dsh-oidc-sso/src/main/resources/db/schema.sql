-- dsh-oidc-sso 建表脚本
-- 适用 MySQL 5.7.28（utf8mb4 / utf8mb4_general_ci，不用 8.x 语法）
-- spring.sql.init.mode=always 每次启动都会重跑，故必须完全幂等：
--   只用 CREATE TABLE IF NOT EXISTS；种子一律 INSERT IGNORE；禁止 ON DUPLICATE KEY UPDATE；
--   老库补列请用 information_schema + PREPARE 条件式 ALTER，字符串内不要放分号。
-- 列名避开 MySQL 保留字（is_enabled / is_used / is_revoked / is_active / is_pkce_required）。

CREATE TABLE IF NOT EXISTS `tbl_oidc_user` (
  `sub` varchar(64) NOT NULL COMMENT 'OIDC subject，稳定不变的用户标识',
  `username` varchar(64) NOT NULL COMMENT '登录名',
  `password_hash` varchar(255) NOT NULL COMMENT 'pbkdf2$iterations$salt$hash',
  `display_name` varchar(128) DEFAULT NULL COMMENT '真实姓名 / 显示名',
  `email` varchar(128) DEFAULT NULL,
  `is_enabled` tinyint(4) NOT NULL DEFAULT '1',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`sub`),
  UNIQUE KEY `uk_oidc_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='OIDC 用户目录';

CREATE TABLE IF NOT EXISTS `tbl_oidc_client` (
  `client_id` varchar(64) NOT NULL,
  `redirect_uris` varchar(1000) NOT NULL COMMENT '逗号分隔，精确匹配；{port} 表示允许任意回环端口',
  `scopes` varchar(255) NOT NULL DEFAULT 'openid profile email',
  `is_pkce_required` tinyint(4) NOT NULL DEFAULT '1',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`client_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='OIDC 客户端注册（public client，强制 PKCE）';

INSERT IGNORE INTO `tbl_oidc_client` (`client_id`, `redirect_uris`, `scopes`, `is_pkce_required`) VALUES
('dsh-manager-console', 'http://127.0.0.1:5173/oidc/callback,http://localhost:5173/oidc/callback', 'openid profile email', 1),
('wall-harness-desk', 'http://127.0.0.1:{port}/oauth/callback', 'openid profile email', 1);

-- 老库补登记：管控端 dev server 在部分环境只监听 IPv6 ::1，浏览器 origin 为 http://localhost:5173，
-- 与 http://127.0.0.1:5173 是两个不同的 origin，redirect_uri 精确匹配必须分别注册。
-- 幂等：仅当尚未包含该回调时追加，不覆盖已有的自定义回调；每次启动重跑不会重复追加。
UPDATE `tbl_oidc_client`
SET `redirect_uris` = CONCAT(`redirect_uris`, ',http://localhost:5173/oidc/callback')
WHERE `client_id` = 'dsh-manager-console'
  AND `redirect_uris` NOT LIKE '%http://localhost:5173/oidc/callback%';

CREATE TABLE IF NOT EXISTS `tbl_oidc_auth_code` (
  `code` varchar(128) NOT NULL,
  `client_id` varchar(64) NOT NULL,
  `sub` varchar(64) NOT NULL,
  `redirect_uri` varchar(512) NOT NULL,
  `scope` varchar(255) DEFAULT NULL,
  `nonce` varchar(255) DEFAULT NULL,
  `code_challenge` varchar(128) NOT NULL,
  `expires_at` bigint(20) NOT NULL COMMENT 'epoch seconds',
  `auth_time` bigint(20) NOT NULL DEFAULT '0' COMMENT '用户实际认证时间',
  `is_used` tinyint(4) NOT NULL DEFAULT '0',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`code`),
  KEY `idx_oidc_code_exp` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='一次性授权码';

CREATE TABLE IF NOT EXISTS `tbl_oidc_refresh_token` (
  `token_hash` char(64) NOT NULL COMMENT '令牌明文的 SHA-256，明文不落库',
  `sub` varchar(64) NOT NULL,
  `client_id` varchar(64) NOT NULL,
  `scope` varchar(255) DEFAULT NULL,
  `expires_at` bigint(20) NOT NULL,
  `is_revoked` tinyint(4) NOT NULL DEFAULT '0',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`token_hash`),
  KEY `idx_oidc_refresh_sub` (`sub`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='刷新令牌（轮换制）';

CREATE TABLE IF NOT EXISTS `tbl_oidc_login_session` (
  `session_id` char(64) NOT NULL,
  `sub` varchar(64) NOT NULL,
  `auth_time` bigint(20) NOT NULL,
  `expires_at` bigint(20) NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`session_id`),
  KEY `idx_oidc_session_exp` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='IdP 登录会话，支撑多客户端免密 SSO';

CREATE TABLE IF NOT EXISTS `tbl_oidc_signing_key` (
  `kid` varchar(64) NOT NULL,
  `private_der` text NOT NULL COMMENT 'PKCS8 DER 的 Base64',
  `public_der` text NOT NULL COMMENT 'X509 DER 的 Base64',
  `is_active` tinyint(4) NOT NULL DEFAULT '0',
  `created_at` bigint(20) NOT NULL,
  PRIMARY KEY (`kid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='RS256 签名密钥，按 kid 支持轮换';

-- ===== RBAC：用户 -> 角色 -> 权限（NIST RBAC0 扁平模型）=====
-- 接口只按 permission_code 判定，绝不硬编码「ADMIN 角色」；ADMIN 只是默认被授予
-- 全部权限的内置角色。角色/权限映射属可配置数据，初始化由 BootstrapRunner 在
-- 「该角色尚无任何映射」时完成，避免每次启动把管理员手工收回的权限补回来。

CREATE TABLE IF NOT EXISTS `tbl_oidc_role` (
  `role_code` varchar(64) NOT NULL COMMENT '角色编码，如 ADMIN / USER',
  `role_name` varchar(64) NOT NULL COMMENT '角色显示名',
  `description` varchar(255) DEFAULT NULL,
  `is_builtin` tinyint(4) NOT NULL DEFAULT '0' COMMENT '内置角色不允许删除',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='RBAC 角色定义';

CREATE TABLE IF NOT EXISTS `tbl_oidc_permission` (
  `permission_code` varchar(64) NOT NULL COMMENT '权限点，如 user:delete',
  `permission_name` varchar(64) NOT NULL COMMENT '权限显示名',
  `description` varchar(255) DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`permission_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='RBAC 权限点定义';

CREATE TABLE IF NOT EXISTS `tbl_oidc_user_role` (
  `sub` varchar(64) NOT NULL COMMENT '用户 sub',
  `role_code` varchar(64) NOT NULL COMMENT '角色编码',
  `expire_time` datetime DEFAULT NULL COMMENT '角色授权到期时间；NULL=永久，到期后签发令牌与权限计算按 NOW() 过滤；保留行以便续期与审计',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`sub`, `role_code`),
  KEY `idx_oidc_ur_role` (`role_code`),
  KEY `idx_oidc_ur_expire` (`sub`, `expire_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='用户-角色关联（多对多）';

-- 老库幂等补列：MySQL 5.7 无 ADD COLUMN IF NOT EXISTS，用 information_schema + PREPARE。
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_oidc_user_role' AND COLUMN_NAME = 'expire_time'),
  'SELECT 1',
  'ALTER TABLE `tbl_oidc_user_role` ADD COLUMN `expire_time` datetime DEFAULT NULL COMMENT ''角色授权到期时间；NULL=永久，到期后签发令牌与权限计算按 NOW() 过滤；保留行以便续期与审计'' AFTER `role_code`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_oidc_user_role' AND INDEX_NAME = 'idx_oidc_ur_expire'),
  'SELECT 1',
  'CREATE INDEX `idx_oidc_ur_expire` ON `tbl_oidc_user_role` (`sub`, `expire_time`)'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

CREATE TABLE IF NOT EXISTS `tbl_oidc_role_permission` (
  `role_code` varchar(64) NOT NULL COMMENT '角色编码',
  `permission_code` varchar(64) NOT NULL COMMENT '权限点',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`role_code`, `permission_code`),
  KEY `idx_oidc_rp_perm` (`permission_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='角色-权限关联（多对多）';

-- ===== 菜单树：角色与菜单的关联基准 =====
-- 管控端侧栏按「分组 → 菜单项」两层组织（见前端 MainLayout.vue 的 allGroups）。
-- 这里把同一棵树登记成数据，使「角色 ↔ 菜单」成为可配置关系而不是前端硬编码：
--   menu_code       菜单唯一编码，前端菜单项与路由共用（如 model-manage）
--   parent_code     所属分组编码；空表示分组本身（分组不对应页面，不做权限点）
--   permission_code 该菜单对应的权限点；空表示仅登录即可见（如只读监控页）
-- 树形权限继承规则（与 IdP 的 listPermissionsBySub 一致）：
--   拥有父菜单 ⇒ 可见其全部后代菜单；
--   只拥有子菜单 ⇒ 仅可见该子菜单，看不到同级其他菜单。
-- 因此分组本身不需要独立权限点：绑定分组等价于绑定它下面所有叶子菜单。
CREATE TABLE IF NOT EXISTS `tbl_oidc_menu` (
  `menu_code` varchar(64) NOT NULL COMMENT '菜单编码，如 model-manage',
  `menu_name` varchar(64) NOT NULL COMMENT '菜单显示名',
  `parent_code` varchar(64) DEFAULT NULL COMMENT '所属分组编码；空=分组本身',
  `menu_path` varchar(255) NOT NULL COMMENT '物化路径，如 resource/models；用于一次 LIKE 展开子树',
  `route_path` varchar(128) DEFAULT NULL COMMENT '前端路由路径；分组本身无路由',
  `permission_code` varchar(64) DEFAULT NULL COMMENT '该菜单的权限点；空=登录即可见',
  `icon` varchar(64) NOT NULL DEFAULT '' COMMENT '前端图标组件名；空=前端用默认图标',
  `sort_order` int NOT NULL DEFAULT 0 COMMENT '同级排序',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`menu_code`),
  KEY `idx_oidc_menu_parent` (`parent_code`),
  KEY `idx_oidc_menu_path` (`menu_path`),
  KEY `idx_oidc_menu_route` (`route_path`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='管控端菜单树（角色↔菜单关联基准）';

-- 角色与菜单的多对多关联。一行代表「该角色可见该菜单」。
-- 只存直接授权的菜单，不存继承展开后的结果；继承在计算有效权限时展开，
-- 保证「取消父菜单授权」能立刻收回子菜单的可见性。
CREATE TABLE IF NOT EXISTS `tbl_oidc_role_menu` (
  `role_code` varchar(64) NOT NULL COMMENT '角色编码',
  `menu_code` varchar(64) NOT NULL COMMENT '菜单编码',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`role_code`, `menu_code`),
  KEY `idx_oidc_rm_menu` (`menu_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='角色-菜单关联（多对多）';

-- 菜单所需的权限点：auto_grant=1 随菜单授权自动授予（入口权限），
-- auto_grant=0 是页面内动作权限，需单独做功能授权（只用于提示，不参与菜单可见性）。
CREATE TABLE IF NOT EXISTS `tbl_oidc_menu_permission` (
  `menu_code` varchar(64) NOT NULL COMMENT '菜单编码',
  `permission_code` varchar(64) NOT NULL COMMENT '权限点编码',
  `auto_grant` tinyint(4) NOT NULL DEFAULT 0 COMMENT '1=随菜单授权自动授予；0=需单独功能授权',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`menu_code`, `permission_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='菜单-权限点关联（区分入口权限与功能权限）';

-- 角色与权限是「定义」，用 INSERT IGNORE 幂等补充（新增权限点会被自动登记，
-- 已有行不会被覆盖）。映射数据不在这里写，避免重跑覆盖人工配置。
INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('ADMIN', '管理员', '内置管理员，默认授予全部权限', 1),
('USER', '普通用户', '仅可注册、查看与更新自己的资料', 1),
('RELEASE_TRACK', '发版轨迹', '可查看并维护发版记录与客户端安装包', 1),
('RESOURCE_MANAGER', '资源分发管理员', '可进入模型管理与插件市场管理', 1),
('SYSTEM_CONFIG', '系统配置管理员', '可进入通用配置、限流配置与埋点配置', 1),
('FEEDBACK_MANAGER', '反馈管理员', '可在管控端提交、查看全部反馈并流转处理状态', 1),
('RECIPE_MANAGER', '配方管理员', '可在管控端维护客户端配方广场的配方目录', 1),
('WORKSPACE_MANAGER', '工作台管理员', '可在管控端维护客户端工作台目录（归属 profile、插件白名单、技能集）', 1);

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('user:register', '用户注册', '匿名或已登录用户创建新账号'),
('user:read:self', '查看自己', '读取本人资料'),
('user:update:self', '更新自己', '修改本人资料，不含角色与启停状态'),
('user:list', '查询所有用户', '分页列出全部用户'),
('user:read:any', '查询其他用户', '读取任意指定用户资料'),
('user:update:any', '管理其他用户', '修改任意用户资料、分配角色、启停账号'),
('user:delete', '删除用户', '删除指定用户及其关联数据'),
('role:list', '查看角色', '查看角色列表及角色已分配权限'),
('role:manage', '管理角色', '新增/编辑/删除角色、调整角色权限'),
('permission:list', '查看权限', '查看权限点及其被授予的角色'),
('permission:manage', '管理权限', '维护权限点的显示名与说明'),
('release:record:manage', '管理发版记录', '新增/编辑/发布/下线/删除发版记录；查看不校验'),
('release:package:manage', '管理安装包', '上传/发布/下线/删除客户端安装包；查看与下载不校验'),
('model:manage', '模型管理', '进入模型管理菜单并管理模型配置'),
('plugin:manage', '插件市场管理', '进入插件市场管理菜单并维护插件'),
('general-config:manage', '通用配置', '进入通用配置菜单并修改平台级配置'),
('rate-limit:manage', '限流配置', '进入限流配置菜单并调整限流规则'),
('track-config:manage', '埋点配置', '进入埋点配置菜单并维护埋点规则'),
('feedback:manage', '反馈管理', '管控端提交反馈、查看全部反馈、流转状态；无此权限仅看自己提交的'),
('recipe:manage', '配方市场管理', '进入配方管理菜单并维护客户端配方广场目录'),
('workspace:manage', '工作台管理', '进入工作台管理菜单并维护客户端工作台目录；无此权限客户端仍可拉取上架工作台'),
('centrifugo:monitor', '实时通道监控', '进入实时通道运维页查看节点统计、频道与在线连接（只读）'),
('centrifugo:manage', '实时通道管理', '在实时通道运维页手动发布消息、断开客户端连接（有副作用）');

-- 存量账号的角色兜底不放 SQL：只对「完全没有角色」的账号补 USER，
-- 由 BootstrapRunner.backfillUserRole() 在启动时执行，避免每次重跑把管理员
-- 手工调整过的角色配置覆盖回去。全新账号由注册/创建接口显式授予 USER。

-- ===== 菜单树种子（与管控端前端 MainLayout.vue 的分组/菜单项一一对应）=====
-- menu_path 是物化路径（父路径 + '/' + menu_code），用于「拥有父菜单 ⇒ 可见全部子菜单」
-- 的继承在一次 LIKE 里展开，避免 MySQL 5.7 缺少递归 CTE。
-- permission_code 沿用既有权限点；为空表示该菜单对所有登录用户开放（只读页）。
-- 老库补列：icon 是菜单动态化后新增的字段，用 information_schema 条件式 ALTER 保证幂等。
SET @has_menu_icon = (SELECT COUNT(*) FROM information_schema.COLUMNS
                      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_oidc_menu' AND COLUMN_NAME = 'icon');
SET @menu_icon_ddl = IF(@has_menu_icon = 0,
  'ALTER TABLE `tbl_oidc_menu` ADD COLUMN `icon` varchar(64) NOT NULL DEFAULT '''' AFTER `permission_code`',
  'SELECT 1');
PREPARE stmt FROM @menu_icon_ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `icon`, `sort_order`) VALUES
('monitor', '运行监控', NULL, 'monitor', NULL, NULL, 'Monitor', 10),
('online', '实时在线监控', 'monitor', 'monitor/online', '/online', NULL, 'Monitor', 11),
('centrifugo', '实时通道运维', 'monitor', 'monitor/centrifugo', '/centrifugo', 'centrifugo:monitor', 'Connection', 12),
('version-stats', '版本分布统计', 'monitor', 'monitor/version-stats', '/stats/version', NULL, 'PieChart', 13),
('exceptions', '异常追踪', 'monitor', 'monitor/exceptions', '/exceptions', NULL, 'Warning', 14),
('capability', '能力分析', NULL, 'capability', NULL, NULL, 'DataLine', 20),
('capability-analysis', '插件与技能分析', 'capability', 'capability/capability-analysis', '/capability', NULL, 'DataLine', 21),
('resource', '资源分发', NULL, 'resource', NULL, NULL, 'Box', 30),
('models', '模型管理', 'resource', 'resource/models', '/models', 'model:manage', 'Cpu', 31),
('plugins', '插件市场管理', 'resource', 'resource/plugins', '/plugins', 'plugin:manage', 'Box', 32),
('recipes', '配方管理', 'resource', 'resource/recipes', '/recipes', 'recipe:manage', 'Box', 33),
('workspaces', '工作台管理', 'resource', 'resource/workspaces', '/workspaces', NULL, 'Box', 34),
('releases', '发版轨迹', 'resource', 'resource/releases', '/releases', NULL, 'Promotion', 35),
('operation', '用户运营', NULL, 'operation', NULL, NULL, 'ChatDotRound', 40),
('feedback', '用户反馈', 'operation', 'operation/feedback', '/feedback', NULL, 'ChatDotRound', 41),
('feedback-conversations', '反馈会话', 'operation', 'operation/feedback-conversations', '/feedback/conversations', 'feedback:manage', 'ChatLineRound', 42),
-- 系统管理 = 人、权限、审计与审批；系统配置 = 运行参数。两者分开，避免治理动作混进资源分发。
('system-admin', '系统管理', NULL, 'system-admin', NULL, NULL, 'Management', 45),
('users', '用户与权限', 'system-admin', 'system-admin/users', '/users', NULL, 'UserFilled', 46),
('compat-fixes', '版本修正审核', 'system-admin', 'system-admin/compat-fixes', '/compat-fixes', 'compat:fix:review', 'CircleCheck', 47),
('audit-logs', '审计日志', 'system-admin', 'system-admin/audit-logs', '/audit-logs', 'audit:log:view', 'Tickets', 48),
('system', '系统配置', NULL, 'system', NULL, NULL, 'Setting', 50),
('general-config', '通用配置', 'system', 'system/general-config', '/general-config', 'general-config:manage', 'Setting', 51),
('rate-limit-config', '限流配置', 'system', 'system/rate-limit-config', '/rate-limit-config', 'rate-limit:manage', 'Timer', 52),
('track-config', '埋点配置', 'system', 'system/track-config', '/track-config', 'track-config:manage', 'Aim', 53);

-- 角色与菜单的关联：ADMIN 默认关联全部菜单（管理员默认拥有全部菜单）；
-- 其余内置业务角色只关联自己负责的菜单；USER 不关联任何菜单（关联保持为空）。
INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`)
SELECT 'ADMIN', `menu_code` FROM `tbl_oidc_menu`;

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
('RESOURCE_MANAGER', 'models'),
('RESOURCE_MANAGER', 'plugins'),
('RESOURCE_MANAGER', 'compat-fixes'),
('SYSTEM_CONFIG', 'general-config'),
('SYSTEM_CONFIG', 'rate-limit-config'),
('SYSTEM_CONFIG', 'track-config'),
('FEEDBACK_MANAGER', 'feedback-conversations'),
('RECIPE_MANAGER', 'recipes'),
('WORKSPACE_MANAGER', 'workspaces'),
('RELEASE_TRACK', 'releases'),
('SYSTEM_CONFIG', 'audit-logs');

-- 菜单入口权限随菜单授权自动授予（auto_grant=1），来源是菜单自己声明的 permission_code。
INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`)
SELECT `menu_code`, `permission_code`, 1 FROM `tbl_oidc_menu`
WHERE `permission_code` IS NOT NULL AND `permission_code` <> '';

-- 页面内动作权限（auto_grant=0）：勾了菜单也只是能进页面，这些动作要单独功能授权。
INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`) VALUES
('users', 'user:list', 0),
('users', 'user:read:any', 0),
('users', 'user:update:any', 0),
('users', 'user:delete', 0),
('users', 'role:list', 0),
('users', 'role:manage', 0),
('users', 'permission:list', 0),
('users', 'permission:manage', 0),
('recipes', 'recipe:manage', 0),
('recipes', 'recipe:use', 0),
('workspaces', 'workspace:manage', 0),
('releases', 'release:record:manage', 0),
('releases', 'release:package:manage', 0),
('feedback', 'feedback:manage', 0);

-- 老库图标回填：只补空值，不覆盖后续人工调整。
UPDATE `tbl_oidc_menu` SET `icon` = 'Monitor'       WHERE `menu_code` = 'monitor' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Monitor'       WHERE `menu_code` = 'online' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Connection'    WHERE `menu_code` = 'centrifugo' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'PieChart'      WHERE `menu_code` = 'version-stats' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Warning'       WHERE `menu_code` = 'exceptions' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'DataLine'      WHERE `menu_code` IN ('capability', 'capability-analysis') AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Box'           WHERE `menu_code` IN ('resource', 'plugins', 'recipes', 'workspaces') AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Cpu'           WHERE `menu_code` = 'models' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Promotion'     WHERE `menu_code` = 'releases' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'CircleCheck'   WHERE `menu_code` = 'compat-fixes' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'ChatDotRound'  WHERE `menu_code` IN ('operation', 'feedback') AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'ChatLineRound' WHERE `menu_code` = 'feedback-conversations' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Setting'       WHERE `menu_code` IN ('system', 'general-config') AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Timer'         WHERE `menu_code` = 'rate-limit-config' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Aim'           WHERE `menu_code` = 'track-config' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'UserFilled'    WHERE `menu_code` = 'users' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Tickets'       WHERE `menu_code` = 'audit-logs' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Management'    WHERE `menu_code` = 'system-admin' AND `icon` = '';

-- 菜单层级纠正（老库若把审计挂在资源分发或顶级，这里统一收敛到「系统管理」）。
UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'system-admin', `menu_path` = 'system-admin/users'
 WHERE `menu_code` = 'users';
UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'system-admin', `menu_path` = 'system-admin/compat-fixes'
 WHERE `menu_code` = 'compat-fixes';
UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'system-admin', `menu_path` = 'system-admin/audit-logs',
       `permission_code` = 'audit:log:view'
 WHERE `menu_code` = 'audit-logs';

-- ===== 通知公告 / 运行状态（V44）=====
-- 两者都属于「系统管理」下的治理动作：通知公告是管理页（发布/删除/看已读），
-- 运行状态是只读体检页；入口权限随菜单授权自动授予（auto_grant=1）。
INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('notice:manage', '通知公告管理', '发布/删除系统公告，查看通知的已读情况'),
('system:status:view', '运行状态查看', '查看数据库/Redis/Centrifugo/JVM/磁盘等运行状态');

INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `icon`, `sort_order`) VALUES
('notices', '通知公告', 'system-admin', 'system-admin/notices', '/notices', 'notice:manage', 'Bell', 49),
('system-status', '运行状态', 'system-admin', 'system-admin/system-status', '/system-status', 'system:status:view', 'Odometer', 50);

INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`) VALUES
('notices', 'notice:manage', 1),
('system-status', 'system:status:view', 1);

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`) VALUES
('ADMIN', 'notice:manage'),
('ADMIN', 'system:status:view'),
('SYSTEM_CONFIG', 'system:status:view');

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
('ADMIN', 'notices'),
('ADMIN', 'system-status'),
('SYSTEM_CONFIG', 'system-status');

-- ===== 依赖节点维护（V47）=====
-- 节点清单入库后由管控端维护，写接口单独收口；读接口复用 system:status:view。
INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('system:monitor:manage', '运行状态-依赖节点维护', '维护 MySQL / Redis 节点清单，供运行状态逐节点探测');

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`) VALUES
('ADMIN', 'system:monitor:manage'),
('SYSTEM_CONFIG', 'system:monitor:manage');

-- ===== 本地插件/技能（V54）=====
-- 资源分发下新增「本地插件/技能」菜单与角色绑定。入口权限沿用既有 plugin:manage，
-- 不新增权限点；MENU_LOCAL_CAPABILITIES 是仅挂载该菜单的轻量角色，便于按菜单勾选授权。
INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `icon`, `sort_order`) VALUES
('local-capabilities', '本地插件/技能', 'resource', 'resource/local-capabilities', '/local-capabilities', 'plugin:manage', 'Files', 36);

INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`) VALUES
('local-capabilities', 'plugin:manage', 0);

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
('ADMIN', 'local-capabilities'),
('RESOURCE_MANAGER', 'local-capabilities');

INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('MENU_LOCAL_CAPABILITIES', '菜单：本地插件/技能', '勾选该菜单即可查看并配置本地能力共享', 0);

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
('MENU_LOCAL_CAPABILITIES', 'local-capabilities');

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`) VALUES
('MENU_LOCAL_CAPABILITIES', 'plugin:manage');

