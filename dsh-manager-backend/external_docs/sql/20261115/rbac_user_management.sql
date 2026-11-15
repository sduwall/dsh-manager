-- 增量脚本：用户管理 + RBAC（用户 -> 角色 -> 权限）
-- 日期：2026-11-15
-- 适用：MySQL 5.7.28 / utf8mb4，全新环境与存量环境均可重复执行。
-- 执行：mysql --default-character-set=utf8mb4 -uroot -p testdb < rbac_user_management.sql
-- 说明：本脚本只负责「一次性」的建表与种子数据；服务每次启动重跑的幂等建表逻辑
--       见 dsh-oidc-sso/src/main/resources/db/schema.sql（不含权限映射，避免覆盖人工配置）。

CREATE TABLE IF NOT EXISTS `tbl_oidc_role` (
  `role_code` varchar(64) NOT NULL COMMENT '角色编码，如 ADMIN / USER',
  `role_name` varchar(64) NOT NULL COMMENT '角色显示名',
  `description` varchar(255) DEFAULT NULL,
  `is_builtin` tinyint(4) NOT NULL DEFAULT '0' COMMENT '内置角色不允许删除',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='RBAC 角色定义';

CREATE TABLE IF NOT EXISTS `tbl_oidc_permission` (
  `permission_code` varchar(64) NOT NULL COMMENT '权限点，如 user:delete',
  `permission_name` varchar(64) NOT NULL COMMENT '权限显示名',
  `description` varchar(255) DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`permission_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='RBAC 权限点定义';

CREATE TABLE IF NOT EXISTS `tbl_oidc_user_role` (
  `sub` varchar(64) NOT NULL COMMENT '用户 sub',
  `role_code` varchar(64) NOT NULL COMMENT '角色编码',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`sub`, `role_code`),
  KEY `idx_oidc_ur_role` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='用户-角色关联（多对多）';

CREATE TABLE IF NOT EXISTS `tbl_oidc_role_permission` (
  `role_code` varchar(64) NOT NULL COMMENT '角色编码',
  `permission_code` varchar(64) NOT NULL COMMENT '权限点',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`role_code`, `permission_code`),
  KEY `idx_oidc_rp_perm` (`permission_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='角色-权限关联（多对多）';

INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('ADMIN', '管理员', '内置管理员，默认授予全部用户管理权限', 1),
('USER', '普通用户', '仅可注册、查看与更新自己的资料', 1);

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('user:register', '用户注册', '匿名或已登录用户创建新账号'),
('user:read:self', '查看自己', '读取本人资料'),
('user:update:self', '更新自己', '修改本人资料，不含角色与启停状态'),
('user:list', '查询所有用户', '分页列出全部用户'),
('user:read:any', '查询其他用户', '读取任意指定用户资料'),
('user:update:any', '管理其他用户', '修改任意用户资料、分配角色、启停账号'),
('user:delete', '删除用户', '删除指定用户及其关联数据'),
('role:list', '查看角色', '查看角色列表及角色已分配权限'),
('role:manage', '管理角色', '新增/编辑/删除角色、调整角色权限'),
('permission:list', '查看权限', '查看权限点及其被授予的角色'),
('permission:manage', '管理权限', '维护权限点的显示名与说明');

-- 内置角色默认权限：ADMIN 全部，USER 仅自助三项。
-- 只在手工执行时写入；运行中调整角色权限请直接改表，服务重启不会覆盖。
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT 'ADMIN', `permission_code` FROM `tbl_oidc_permission`;

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT 'USER', `permission_code` FROM `tbl_oidc_permission`
WHERE `permission_code` IN ('user:register', 'user:read:self', 'user:update:self');

-- 存量账号兜底：仅给「完全没有任何角色」的账号补 USER，不覆盖已有角色配置。
-- BootstrapRunner 会另外给 bootstrap.username 指定的账号补 ADMIN。
INSERT IGNORE INTO `tbl_oidc_user_role` (`sub`, `role_code`)
SELECT u.`sub`, 'USER' FROM `tbl_oidc_user` u
LEFT JOIN `tbl_oidc_user_role` ur ON ur.`sub` = u.`sub`
WHERE ur.`sub` IS NULL;

-- 存量环境升级：把本次新增的管理类权限点补授予 ADMIN。
-- 只补明确列出的新权限，不覆盖管理员对既有权限的自定义配置（如手工收回 user:delete）。
-- 全新环境走 all_tables.sql 或 BootstrapRunner 的全量初始化，无需执行这段。
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT 'ADMIN', `permission_code` FROM `tbl_oidc_permission`
WHERE `permission_code` IN ('role:list', 'role:manage', 'permission:list', 'permission:manage');
