-- 菜单角色补齐菜单声明的权限点
--
-- 背景：每个叶子菜单自动有 MENU_<菜单编码> 角色，但此前只绑菜单、不绑权限。
-- 按人勾选菜单时只分配该角色，页面入口可见，接口却因缺少 permission 被 403 拦住。
-- 这里把「菜单声明的 permission_code」补到对应菜单角色上，勾菜单即获得该页所需权限。
-- 幂等：INSERT IGNORE，不覆盖已有授权。
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT CONCAT('MENU_', UPPER(REPLACE(m.`menu_code`, '-', '_')), ''),
       m.`permission_code`
FROM `tbl_oidc_menu` m
JOIN `tbl_oidc_permission` p ON p.`permission_code` = m.`permission_code`
WHERE m.`permission_code` IS NOT NULL
  AND m.`permission_code` <> '';
