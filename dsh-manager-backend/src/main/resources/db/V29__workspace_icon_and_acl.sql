-- V29：工作台图标与按工作台授权（关系表）。
--
-- 图标：管控端上传任意图片，后端统一缩放为 64x64 PNG 后以 base64 存 TEXT，
--       随工作台列表一起返回，两端用 CSS 固定显示尺寸，无需独立下载接口。
--
-- 授权：tbl_workspace_grant 一条授权一行（principal_type × principal_id × permission）。
--       不把用户 sub 列表塞进 tbl_workspace 的 JSON 列——用户量大时 JSON 会重复存储、
--       无法用索引按身份查，且并发编辑会整列覆盖。
--         principal_type: ROLE / USER（USER 的 principal_id 为 OIDC stable sub）
--         permission:     MANAGE / USE（管理授权隐含使用）
--       唯一索引 uk_grant 防重复；idx_lookup 支撑「按 sub + roles 精确取授权行」。
--
-- 默认拒绝：无授权行的普通用户两端都不可见；全局 workspace:manage 为超级权限。
-- 兼容：若本地曾应用过带 4 个 *_json 授权列的旧版 V29，这里条件删除它们。
--       这些列在应用时为全空数组，无历史数据需要迁移。
-- 幂等：information_schema 判断 + CREATE TABLE IF NOT EXISTS，可重复执行。

SET @ddl_icon = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_workspace' AND COLUMN_NAME = 'icon_base64'),
  'SELECT 1',
  'ALTER TABLE tbl_workspace ADD COLUMN icon_base64 TEXT NOT NULL COMMENT ''64x64 PNG base64；空=无图标'' AFTER desc_en'
);
PREPARE ddl_icon_stmt FROM @ddl_icon;
EXECUTE ddl_icon_stmt;
DEALLOCATE PREPARE ddl_icon_stmt;

-- 旧版 V29 遗留的 4 个 JSON 授权列：存在则删除（无数据需迁移）。
SET @drop_manage_roles = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_workspace' AND COLUMN_NAME = 'manage_roles_json'),
  'ALTER TABLE tbl_workspace DROP COLUMN manage_roles_json', 'SELECT 1'
);
PREPARE drop_manage_roles_stmt FROM @drop_manage_roles;
EXECUTE drop_manage_roles_stmt;
DEALLOCATE PREPARE drop_manage_roles_stmt;

SET @drop_use_roles = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_workspace' AND COLUMN_NAME = 'use_roles_json'),
  'ALTER TABLE tbl_workspace DROP COLUMN use_roles_json', 'SELECT 1'
);
PREPARE drop_use_roles_stmt FROM @drop_use_roles;
EXECUTE drop_use_roles_stmt;
DEALLOCATE PREPARE drop_use_roles_stmt;

SET @drop_manage_users = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_workspace' AND COLUMN_NAME = 'manage_users_json'),
  'ALTER TABLE tbl_workspace DROP COLUMN manage_users_json', 'SELECT 1'
);
PREPARE drop_manage_users_stmt FROM @drop_manage_users;
EXECUTE drop_manage_users_stmt;
DEALLOCATE PREPARE drop_manage_users_stmt;

SET @drop_use_users = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_workspace' AND COLUMN_NAME = 'use_users_json'),
  'ALTER TABLE tbl_workspace DROP COLUMN use_users_json', 'SELECT 1'
);
PREPARE drop_use_users_stmt FROM @drop_use_users;
EXECUTE drop_use_users_stmt;
DEALLOCATE PREPARE drop_use_users_stmt;

-- 关系表：一个 (工作台, 主体, 权限) 组合一行。
CREATE TABLE IF NOT EXISTS `tbl_workspace_grant` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `workspace_id` BIGINT NOT NULL COMMENT '工作台 id',
  `principal_type` VARCHAR(16) NOT NULL COMMENT '主体类型：ROLE=角色编码 / USER=用户 stable sub',
  `principal_id` VARCHAR(128) NOT NULL COMMENT '角色编码或用户 stable sub',
  `permission` VARCHAR(16) NOT NULL COMMENT '权限：MANAGE=可管理（隐含使用） / USE=仅可使用',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_grant` (`workspace_id`, `principal_type`, `principal_id`, `permission`),
  KEY `idx_lookup` (`principal_type`, `principal_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台授权：角色/用户 × 管理/使用';
