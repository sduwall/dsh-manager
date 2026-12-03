-- 验证「角色 ↔ 菜单」的树状继承（MySQL 5.7 实测）。
-- 用真实 SQL 跑 IdP 的有效权限计算，验证：
--   1. 关联父菜单 ⇒ 可见其全部后代菜单的权限点
--   2. 只关联子菜单 ⇒ 看不到同级其他菜单
--   3. 未关联菜单的角色 ⇒ 菜单关联为空
-- 全程在事务内执行并回滚，不污染开发库。

START TRANSACTION;

-- 1) 造一个只关联「模型管理」子菜单的角色
INSERT INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`)
VALUES ('T_CHILD', '测试-仅子菜单', '验证用', 0);

INSERT INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`)
VALUES ('T_CHILD', 'models');

-- 2) 造一个关联父分组「资源分发」的角色
INSERT INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`)
VALUES ('T_PARENT', '测试-父分组', '验证用', 0);

INSERT INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`)
VALUES ('T_PARENT', 'resource');

-- 3) 一个完全不关联菜单的角色
INSERT INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`)
VALUES ('T_NONE', '测试-无菜单', '验证用', 0);

-- 用真实用户身份验证：造 3 个用户，各挂一个角色
INSERT INTO `tbl_oidc_user` (`sub`, `username`, `password_hash`, `display_name`, `is_enabled`)
VALUES ('t-child', 't_child_user', 'x', '测试', 1),
       ('t-parent', 't_parent_user', 'x', '测试', 1),
       ('t-none', 't_none_user', 'x', '测试', 1);

INSERT INTO `tbl_oidc_user_role` (`sub`, `role_code`) VALUES
('t-child', 'T_CHILD'),
('t-parent', 'T_PARENT'),
('t-none', 'T_NONE');

-- ===== 有效权限计算（与 IdP listPermissionsBySubWithMenus 同源 SQL）=====
SELECT 'CASE1_仅子菜单' AS scenario, u.sub,
       GROUP_CONCAT(DISTINCT m.menu_code ORDER BY m.menu_code) AS visible_menus,
       GROUP_CONCAT(DISTINCT m.permission_code ORDER BY m.permission_code) AS visible_permissions
FROM `tbl_oidc_user_role` ur
JOIN `tbl_oidc_role_menu` rm ON rm.role_code = ur.role_code
JOIN `tbl_oidc_menu` m
  ON m.menu_path = (SELECT m2.menu_path FROM `tbl_oidc_menu` m2 WHERE m2.menu_code = rm.menu_code)
  OR m.menu_path LIKE CONCAT((SELECT m3.menu_path FROM `tbl_oidc_menu` m3 WHERE m3.menu_code = rm.menu_code), '/%')
JOIN `tbl_oidc_permission` mp ON mp.permission_code = m.permission_code
JOIN `tbl_oidc_user` u ON u.sub = ur.sub
WHERE ur.sub IN ('t-child', 't-parent', 't-none')
GROUP BY u.sub;

-- ===== 菜单关联（直接授权，不含继承）=====
SELECT 'CASE2_直接关联' AS scenario, r.role_code,
       COUNT(rm.menu_code) AS direct_menu_count,
       GROUP_CONCAT(rm.menu_code ORDER BY rm.menu_code) AS direct_menus
FROM `tbl_oidc_role` r
LEFT JOIN `tbl_oidc_role_menu` rm ON rm.role_code = r.role_code
WHERE r.role_code IN ('T_CHILD', 'T_PARENT', 'T_NONE', 'USER', 'ADMIN')
GROUP BY r.role_code;

ROLLBACK;
