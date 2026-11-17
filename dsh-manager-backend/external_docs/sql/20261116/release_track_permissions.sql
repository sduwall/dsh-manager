-- 发版轨迹权限改造（MySQL 5.7 / utf8mb4，幂等可重复执行）
--
-- 口径：
--   1. 所有已登录用户仍可查看发版记录与安装包（查询接口不校验写权限）；
--   2. 新增/编辑/发布/下线/删除发版记录需要 release:record:manage；
--   3. 上传/发布/下线/删除安装包需要 release:package:manage；
--   4. 默认角色「发版轨迹」(RELEASE_TRACK) 同时具备上述两个权限；
--   5. 管理员默认具备「发版轨迹」角色。
--
-- 手工执行本脚本可立即生效，无需等待 IdP 重启；全新环境用 all_tables.sql。

INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('RELEASE_TRACK', '发版轨迹', '可查看并维护发版记录与客户端安装包', 1);

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('release:record:manage', '管理发版记录', '新增/编辑/发布/下线/删除发版记录；查看不校验'),
('release:package:manage', '管理安装包', '上传/发布/下线/删除客户端安装包；查看与下载不校验');

-- 发版轨迹角色只授予两个写权限；查看能力对所有已登录用户开放，不需要单独权限点。
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT 'RELEASE_TRACK', `permission_code` FROM `tbl_oidc_permission`
WHERE `permission_code` IN ('release:record:manage', 'release:package:manage');

-- 管理员补授发版轨迹角色。用派生表包一层，避免 INSERT ... SELECT 直接引用目标表。
INSERT IGNORE INTO `tbl_oidc_user_role` (`sub`, `role_code`)
SELECT admin_subs.`sub`, 'RELEASE_TRACK'
FROM (SELECT `sub` FROM `tbl_oidc_user_role` WHERE `role_code` = 'ADMIN') admin_subs;

-- 复核：应有 1 个 RELEASE_TRACK 角色、2 个权限、2 条角色权限映射，
-- 且每个 ADMIN 用户都多一条 RELEASE_TRACK 用户角色。
SELECT r.`role_code`, r.`role_name`, COUNT(rp.`permission_code`) AS permission_count
FROM `tbl_oidc_role` r
LEFT JOIN `tbl_oidc_role_permission` rp ON rp.`role_code` = r.`role_code`
WHERE r.`role_code` = 'RELEASE_TRACK'
GROUP BY r.`role_code`, r.`role_name`;

SELECT `permission_code`, `permission_name` FROM `tbl_oidc_permission`
WHERE `permission_code` LIKE 'release:%'
ORDER BY `permission_code`;
