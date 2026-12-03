-- V40：新增「系统管理」一级菜单，收纳「用户与权限 / 版本修正审核 / 审计日志」。
--
-- 判断依据：
--   - 审计与审批属于治理动作，不属于「资源分发」；
--   - 但审计也不适合像监控页那样单独做一级菜单，零散且占位；
--   - 原有「系统配置」装的是运行参数（通用配置/限流/埋点），与人和治理混在一起反而更乱。
-- 因此：系统配置 = 参数；系统管理 = 人、权限、审计与审批。
--
-- 幂等：INSERT IGNORE + UPDATE。

INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `icon`, `sort_order`)
VALUES ('system-admin', '系统管理', NULL, 'system-admin', NULL, NULL, 'Management', 45);

UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'system-admin', `menu_path` = 'system-admin/users', `sort_order` = 41
 WHERE `menu_code` = 'users';

UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'system-admin', `menu_path` = 'system-admin/compat-fixes', `sort_order` = 42
 WHERE `menu_code` = 'compat-fixes';

UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'system-admin', `menu_path` = 'system-admin/audit-logs', `sort_order` = 43
 WHERE `menu_code` = 'audit-logs';

UPDATE `tbl_oidc_menu`
   SET `icon` = 'Management', `sort_order` = 45
 WHERE `menu_code` = 'system-admin';

-- 管理员默认可见；其余角色沿用原有直接绑定（移动父级不改变其直接授权的叶子菜单）。
INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`)
SELECT r.`role_code`, 'system-admin' FROM `tbl_oidc_role` r
WHERE r.`role_code` = 'ADMIN';

-- 版本修正审核：ADMIN 与拥有 compat:fix:review 的资源管理员都能看到入口。
INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
('ADMIN', 'compat-fixes'),
('RESOURCE_MANAGER', 'compat-fixes');
