-- V44：系统管理下新增「通知公告」与「运行状态」，并补齐权限点与角色绑定。
--
-- 设计延续 V40/V42：
--   系统管理 = 人、权限、审计、审批 + 公告 + 运行状态（都是治理动作）；
--   通知公告页本身是管理页（发布/删除/看已读），入口权限即 notice:manage，
--   随菜单授权自动获得（auto_grant=1）；运行状态是只读页，同理。
--
-- 幂等：INSERT IGNORE / UPDATE 覆盖固定字段。

-- 1) 权限点定义
INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
  ('notice:manage', '通知公告管理', '发布/删除系统公告，查看通知的已读情况'),
  ('system:status:view', '运行状态查看', '查看数据库/Redis/Centrifugo/JVM/磁盘等运行状态');

-- 2) 菜单
INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `icon`, `sort_order`)
VALUES
  ('notices', '通知公告', 'system-admin', 'system-admin/notices', '/notices', 'notice:manage', 'Bell', 44),
  ('system-status', '运行状态', 'system-admin', 'system-admin/system-status', '/system-status', 'system:status:view', 'Odometer', 46);

UPDATE `tbl_oidc_menu` SET `parent_code` = 'system-admin',
       `menu_path` = 'system-admin/notices', `route_path` = '/notices',
       `permission_code` = 'notice:manage', `icon` = 'Bell', `sort_order` = 44
 WHERE `menu_code` = 'notices';

UPDATE `tbl_oidc_menu` SET `parent_code` = 'system-admin',
       `menu_path` = 'system-admin/system-status', `route_path` = '/system-status',
       `permission_code` = 'system:status:view', `icon` = 'Odometer', `sort_order` = 46
 WHERE `menu_code` = 'system-status';

-- 3) 菜单所需权限点（入口权限随菜单授权自动授予）
INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`) VALUES
  ('notices', 'notice:manage', 1),
  ('system-status', 'system:status:view', 1);

-- 4) 角色绑定：管理员两个都可见；系统配置管理员能看运行状态
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`) VALUES
  ('ADMIN', 'notice:manage'),
  ('ADMIN', 'system:status:view'),
  ('SYSTEM_CONFIG', 'system:status:view');

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
  ('ADMIN', 'notices'),
  ('ADMIN', 'system-status'),
  ('SYSTEM_CONFIG', 'system-status');

-- 5) 菜单角色：与 IdP BootstrapRunner.ensureMenuRoles 的口径保持一致
INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
  ('MENU_NOTICES', '菜单：通知公告', '勾选该菜单即可进入通知公告页', 0),
  ('MENU_SYSTEM_STATUS', '菜单：运行状态', '勾选该菜单即可查看运行状态', 0);

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
  ('MENU_NOTICES', 'notices'),
  ('MENU_SYSTEM_STATUS', 'system-status');

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`) VALUES
  ('MENU_NOTICES', 'notice:manage'),
  ('MENU_SYSTEM_STATUS', 'system:status:view');
