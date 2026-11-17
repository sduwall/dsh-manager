-- 用户反馈权限改造（MySQL 5.7 / utf8mb4，幂等可重复执行）
--
-- 口径：
--   1. 新增权限点 feedback:manage：管控端提交反馈、查看全部反馈、流转处理状态。
--   2. 新增内置角色 FEEDBACK_MANAGER，仅含该权限点。
--   3. 管理员默认补授该角色，因此天然拥有反馈管理权限。
--   4. 无此权限的普通用户在管控端只能查看自己提交的反馈（按 OIDC sub 隔离），
--      不能提交、不能流转状态；桌面客户端反馈走埋点上报，不受影响。
--
-- 手工执行本脚本可立即生效，无需等待 IdP 重启；全新环境由 schema.sql 种子覆盖。
-- 注意：权限是「定义」，不可运行时增删；本脚本只补定义与内置映射，不碰人工配置过的映射。
-- 执行本脚本后需重启 dsh-manager-backend 使新的权限点常量在鉴权中生效（仅改配置表不需要，
-- 但反馈接口的隔离逻辑是代码改动，必须随版本发布）。

INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('FEEDBACK_MANAGER', '反馈管理员', '可在管控端提交、查看全部反馈并流转处理状态', 1);

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('feedback:manage', '反馈管理', '管控端提交反馈、查看全部反馈、流转状态；无此权限仅看自己提交的');

-- 反馈管理员的权限映射（用派生表包一层，避免 INSERT ... SELECT 直接引用目标表）
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT 'FEEDBACK_MANAGER', p.`permission_code`
FROM `tbl_oidc_permission` p
WHERE p.`permission_code` = 'feedback:manage';

-- 管理员补授反馈管理角色；已是成员的 INSERT IGNORE 无副作用
INSERT IGNORE INTO `tbl_oidc_user_role` (`sub`, `role_code`)
SELECT admin_subs.`sub`, 'FEEDBACK_MANAGER'
FROM (SELECT `sub` FROM `tbl_oidc_user_role` WHERE `role_code` = 'ADMIN') admin_subs;

-- 复核：FEEDBACK_MANAGER 应有 1 条权限；每个 ADMIN 用户应多 1 条用户角色
SELECT r.`role_code`, r.`role_name`, COUNT(rp.`permission_code`) AS permission_count
FROM `tbl_oidc_role` r
LEFT JOIN `tbl_oidc_role_permission` rp ON rp.`role_code` = r.`role_code`
WHERE r.`role_code` = 'FEEDBACK_MANAGER'
GROUP BY r.`role_code`, r.`role_name`;

SELECT `permission_code`, `permission_name` FROM `tbl_oidc_permission`
WHERE `permission_code` = 'feedback:manage';
