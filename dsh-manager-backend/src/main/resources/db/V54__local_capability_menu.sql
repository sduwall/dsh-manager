-- V54：资源分发下新增「本地插件/技能」菜单与角色绑定。
--
-- 口径：本地能力是用户自己装的东西，管理员在这里看全量、配共享；
-- 入口权限沿用 plugin:manage（与插件市场管理同一批人），不新增权限点。
--
-- 幂等：INSERT IGNORE / UPDATE 覆盖固定字段。

INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `icon`, `sort_order`)
VALUES
  ('local-capabilities', '本地插件/技能', 'resource', 'resource/local-capabilities', '/local-capabilities', 'plugin:manage', 'Files', 36);

UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'resource', `menu_path` = 'resource/local-capabilities',
       `route_path` = '/local-capabilities', `permission_code` = 'plugin:manage',
       `icon` = 'Files', `sort_order` = 36
 WHERE `menu_code` = 'local-capabilities';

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
