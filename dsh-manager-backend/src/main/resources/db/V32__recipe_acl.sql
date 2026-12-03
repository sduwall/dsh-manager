-- V32：配方（profile 配方）独立授权。
--
-- 背景：工作台自 V29/V30 起有 tbl_workspace_grant（管理 / 使用，按角色或用户一行），
--      但配方只有全局 recipe:manage，客户端「配方广场」对所有登录用户全量下发，无法限定谁能用。
--
-- 本版本：
--   1. tbl_recipe_grant  配方授权行：一条 = (配方, 主体, 权限)。与管理 / 使用两权限正交，
--      主体只有全局 ROLE 与 USER 两种（配方没有本地角色，不引入第二套角色体系）。
--   2. recipe:use        全局超权：可使用「配方广场」全部配方（少量场景下比逐条授权省事）。
--   3. 菜单放开          配方管理菜单不再按 recipe:manage 卡入口：配方级管理/使用授权的人也要能进页面，
--      列表由后端按授权过滤，按钮按 canManage 控制（与工作台管理页同口径）。
--
-- 继承规则（见 RecipeAcl / ProfileAccessResolver，单向）：
--   配方归属一个「建议 profile」。若当前用户对该 profile 下任一工作台有使用 / 管理权
--   （tbl_workspace_grant），则默认对该 profile 的配方有使用 / 管理权，无需再逐条授权。
--   反向不成立：拿到配方权限不会让人获得该 profile 下任何工作台的权限，
--   工作台准入仍只看 tbl_workspace_grant。
--   profile 的键同时接受 profile_code 与 workspace_code 两种写法，
--   因为历史配方数据里「建议 Profile」实际填的是工作台码（如 wall-web）。
--
-- 默认拒绝：配方既没有授权行、其 profile 下也没有你可用的工作台时，客户端与管控端都看不到它。
--          内置 ADMIN 角色 / 全局 recipe:manage / recipe:use 不受此限。
--
-- 幂等：CREATE TABLE IF NOT EXISTS，种子一律 INSERT IGNORE，可重复执行。

CREATE TABLE IF NOT EXISTS `tbl_recipe_grant` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `recipe_id` bigint(20) NOT NULL COMMENT 'tbl_recipe.id',
  `principal_type` varchar(16) NOT NULL COMMENT '主体类型：ROLE=全局角色编码 / USER=用户 stable sub',
  `principal_id` varchar(128) NOT NULL COMMENT '角色编码或用户 sub',
  `permission` varchar(16) NOT NULL COMMENT '权限：MANAGE=可维护该配方（隐含使用） / USE=仅可使用',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_recipe_grant` (`recipe_id`, `principal_type`, `principal_id`, `permission`),
  KEY `idx_recipe_id` (`recipe_id`),
  KEY `idx_principal` (`principal_type`, `principal_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配方授权（一条授权一行，管理隐含使用）';

-- 全局超权：可使用全部配方（不落授权行，随 access_token 的 permissions 下发）
INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('recipe:use', '配方使用', '可使用客户端「配方广场」全部配方；单条配方的使用授权走 tbl_recipe_grant');

-- 配方管理员天然可用全部配方
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT 'RECIPE_MANAGER', 'recipe:use'
  FROM DUAL
 WHERE EXISTS (SELECT 1 FROM `tbl_oidc_role` WHERE `role_code` = 'RECIPE_MANAGER')
   AND EXISTS (SELECT 1 FROM `tbl_oidc_permission` WHERE `permission_code` = 'recipe:use');

-- 菜单入口放开：配方管理页对所有管控端登录用户可见，可见范围由授权决定
UPDATE `tbl_oidc_menu` SET `permission_code` = NULL
 WHERE `menu_code` = 'recipes' AND `permission_code` = 'recipe:manage';

-- 复核
SELECT r.`recipe_code`, r.`suggested_profile`, COUNT(g.`id`) AS grants
  FROM `tbl_recipe` r LEFT JOIN `tbl_recipe_grant` g ON g.`recipe_id` = r.`id`
 GROUP BY r.`id`, r.`recipe_code`, r.`suggested_profile`
 ORDER BY r.`id`;
