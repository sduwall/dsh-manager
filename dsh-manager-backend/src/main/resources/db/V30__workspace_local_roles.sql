-- V30：工作台本地角色与成员。
--
-- 背景：原「管理角色 / 使用角色」下拉来自 IdP 全局角色表，管理员可能误选其他场景的角色。
--      本版本把工作台角色收敛为工作台私有：角色只归属一个工作台，显式标记 scene_code=WORKSPACE。
--
-- 表：
--   tbl_workspace_role         角色定义（workspace_id + scene_code + role_code 唯一）
--   tbl_workspace_role_member  角色成员（角色 → 用户 stable sub）
--
-- 授权：tbl_workspace_grant 的主主体类型增加 WORKSPACE_ROLE，principal_id 存工作台角色编码。
--       ACL 解析当前用户的全局角色、stable sub 与工作台角色成员三类身份，默认拒绝不变。
-- 兼容：原 ROLE / USER 授权行保持有效；不使用外键，避免与既有表的维护方式冲突。
-- 幂等：CREATE TABLE IF NOT EXISTS + information_schema 判断，可重复执行。

CREATE TABLE IF NOT EXISTS `tbl_workspace_role` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `workspace_id` bigint(20) NOT NULL COMMENT '归属工作台 id；一个角色只归属一个工作台',
  `scene_code` varchar(32) NOT NULL DEFAULT 'WORKSPACE' COMMENT '场景编码：当前仅 WORKSPACE',
  `role_code` varchar(64) NOT NULL COMMENT '工作台内角色编码，同一工作台内唯一且创建后不变',
  `role_name` varchar(128) NOT NULL COMMENT '角色显示名',
  `description` varchar(512) DEFAULT '' COMMENT '说明',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_workspace_role` (`workspace_id`, `scene_code`, `role_code`),
  KEY `idx_scene_workspace` (`scene_code`, `workspace_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台本地角色（角色只归属一个工作台）';

CREATE TABLE IF NOT EXISTS `tbl_workspace_role_member` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `role_id` bigint(20) NOT NULL COMMENT 'tbl_workspace_role.id',
  `user_sub` varchar(128) NOT NULL COMMENT 'OIDC stable sub',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_member` (`role_id`, `user_sub`),
  KEY `idx_user_sub` (`user_sub`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台角色成员：角色 × 用户 stable sub';

-- 更新字段注释，类型/长度不变；即使历史库已建表也能补上主体类型说明。
ALTER TABLE `tbl_workspace_grant`
  MODIFY COLUMN `principal_type` varchar(16) NOT NULL
  COMMENT '主体类型：ROLE=全局角色编码 / USER=用户 stable sub / WORKSPACE_ROLE=工作台角色编码';
