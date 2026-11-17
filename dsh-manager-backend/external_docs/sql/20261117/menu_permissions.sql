-- 菜单权限改造（MySQL 5.7 / utf8mb4，幂等可重复执行）
--
-- 口径：
--   1. 模型管理 / 插件市场管理 / 通用配置 / 限流配置 / 埋点配置五个菜单，
--      无对应权限点则不展示，路由守卫也拦截直接输 URL。
--   2. 新增 5 个权限点：
--        model:manage / plugin:manage / general-config:manage /
--        rate-limit:manage / track-config:manage
--   3. 新增 2 个内置业务角色：
--        RESOURCE_MANAGER（资源分发）= 模型 + 插件
--        SYSTEM_CONFIG（系统配置）   = 通用配置 + 限流 + 埋点
--   4. 管理员默认补授这两个角色，因此天然拥有全部菜单权限。
--
-- 手工执行本脚本可立即生效，无需等待 IdP 重启；全新环境由 schema.sql 种子覆盖。
-- 注意：权限是「定义」，不可运行时增删；本脚本只补定义与内置映射，不碰人工配置过的映射。

INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('RESOURCE_MANAGER', '资源分发管理员', '可进入模型管理与插件市场管理', 1),
('SYSTEM_CONFIG', '系统配置管理员', '可进入通用配置、限流配置与埋点配置', 1);

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('model:manage', '模型管理', '进入模型管理菜单并管理模型配置'),
('plugin:manage', '插件市场管理', '进入插件市场管理菜单并维护插件'),
('general-config:manage', '通用配置', '进入通用配置菜单并修改平台级配置'),
('rate-limit:manage', '限流配置', '进入限流配置菜单并调整限流规则'),
('track-config:manage', '埋点配置', '进入埋点配置菜单并维护埋点规则');

-- 两个业务角色的权限映射（用派生表包一层，避免 INSERT ... SELECT 直接引用目标表）
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT roles.`role_code`, p.`permission_code`
FROM (SELECT 'RESOURCE_MANAGER' AS `role_code` UNION ALL SELECT 'SYSTEM_CONFIG') roles
JOIN `tbl_oidc_permission` p
  ON (roles.`role_code` = 'RESOURCE_MANAGER' AND p.`permission_code` IN ('model:manage', 'plugin:manage'))
  OR (roles.`role_code` = 'SYSTEM_CONFIG' AND p.`permission_code` IN ('general-config:manage', 'rate-limit:manage', 'track-config:manage'));

-- 管理员补授两个业务角色；已是成员的 INSERT IGNORE 无副作用
INSERT IGNORE INTO `tbl_oidc_user_role` (`sub`, `role_code`)
SELECT admin_subs.`sub`, roles.`role_code`
FROM (SELECT `sub` FROM `tbl_oidc_user_role` WHERE `role_code` = 'ADMIN') admin_subs
CROSS JOIN (SELECT 'RESOURCE_MANAGER' AS `role_code` UNION ALL SELECT 'SYSTEM_CONFIG') roles;

-- 复核：两个角色各有 2 / 3 条权限，每个 ADMIN 用户各多 2 条用户角色
SELECT r.`role_code`, r.`role_name`, COUNT(rp.`permission_code`) AS permission_count
FROM `tbl_oidc_role` r
LEFT JOIN `tbl_oidc_role_permission` rp ON rp.`role_code` = r.`role_code`
WHERE r.`role_code` IN ('RESOURCE_MANAGER', 'SYSTEM_CONFIG')
GROUP BY r.`role_code`, r.`role_name`;

SELECT `permission_code`, `permission_name` FROM `tbl_oidc_permission`
WHERE `permission_code` IN ('model:manage', 'plugin:manage',
                           'general-config:manage', 'rate-limit:manage', 'track-config:manage')
ORDER BY `permission_code`;
