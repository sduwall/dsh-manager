-- 菜单所需的权限点：区分「随菜单授权自动获得」与「需另行功能授权」
--
-- 背景：菜单授权只解决入口可见性，页面内动作还要看接口权限点。此前菜单表只能挂一个
-- permission_code，无法表达「这个菜单还额外需要哪些功能权限」，配置时看不出来。
-- 本表按菜单登记所需权限点：
--   auto_grant = 1：菜单声明的入口权限，分配菜单角色时自动授予（勾菜单即可进页面）；
--   auto_grant = 0：页面内的功能权限（增删改、审批、看审计等），需单独做「功能授权」。
-- 幂等：CREATE IF NOT EXISTS + INSERT IGNORE。
CREATE TABLE IF NOT EXISTS `tbl_oidc_menu_permission` (
  `menu_code`       varchar(64) NOT NULL,
  `permission_code` varchar(64) NOT NULL,
  `auto_grant`      tinyint(4)  NOT NULL DEFAULT 0,
  `create_time`     datetime    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`menu_code`, `permission_code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 菜单表上已有的入口权限：随菜单授权自动授予
INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`)
SELECT m.`menu_code`, m.`permission_code`, 1
FROM `tbl_oidc_menu` m
WHERE m.`permission_code` IS NOT NULL
  AND m.`permission_code` <> '';

-- 页面内的功能权限（auto_grant = 0）：勾了菜单也只是能进页面，这些动作要单独授权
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
