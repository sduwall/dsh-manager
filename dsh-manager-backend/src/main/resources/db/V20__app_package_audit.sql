-- V20 安装包上传/下载的真实用户审计。
--
-- 背景：接入标准 OIDC 后，安装包上传不再写死 "admin"，下载也不再是匿名请求。
--   本脚本给 tbl_app_package 补 3 个操作人列，并新增下载记录表。
--
-- 【幂等铁律】verify profile 的 spring.sql.init.mode=always 每次启动重跑全部
--   schema-locations，故：
--     * 建表只用 CREATE TABLE IF NOT EXISTS
--     * 补列用 information_schema.COLUMNS + PREPARE 条件式 ALTER（MySQL 5.7 无 IF NOT EXISTS）
--     * 动态 SQL 字符串内一律不放分号（ScriptUtils 会按 ';' 切语句）
--     * 不写任何 INSERT / UPDATE 业务数据
--
-- 执行方式：verify profile 由 application-verify.yml 自动执行本脚本；
--   dev / prod 手工执行 external_docs/sql/20261113/app_package_audit.sql。

-- ===== tbl_app_package：补真实操作人字段 =====

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_app_package' AND COLUMN_NAME = 'create_by_name'),
  'SELECT 1',
  'ALTER TABLE `tbl_app_package` ADD COLUMN `create_by_name` VARCHAR(128) DEFAULT NULL COMMENT ''上传人显示名（OIDC name / preferred_username）'' AFTER `create_by`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_app_package' AND COLUMN_NAME = 'update_by'),
  'SELECT 1',
  'ALTER TABLE `tbl_app_package` ADD COLUMN `update_by` VARCHAR(64) DEFAULT NULL COMMENT ''最后操作人的 OIDC sub'' AFTER `create_time`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_app_package' AND COLUMN_NAME = 'update_by_name'),
  'SELECT 1',
  'ALTER TABLE `tbl_app_package` ADD COLUMN `update_by_name` VARCHAR(128) DEFAULT NULL COMMENT ''最后操作人显示名'' AFTER `update_by`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- ===== tbl_app_package_download_log：安装包下载记录 =====
-- 用户标识只存 OIDC 标准 sub + 展示名，不引用 IdP 私有表，替换 Keycloak/dex 后仍能对账。

CREATE TABLE IF NOT EXISTS `tbl_app_package_download_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '客户端上报的幂等键（重试/断点续传去重；直连下载为 NULL）',
  `package_id` bigint(20) NOT NULL COMMENT 'tbl_app_package.id',
  `dsh_version` varchar(32) NOT NULL COMMENT '下载时的版本快照',
  `os` varchar(16) NOT NULL DEFAULT '' COMMENT '下载时的平台快照',
  `arch` varchar(16) NOT NULL DEFAULT '' COMMENT '下载时的架构快照',
  `file_name` varchar(255) DEFAULT NULL COMMENT '下载时的文件名快照',
  `user_sub` varchar(64) NOT NULL DEFAULT '' COMMENT 'OIDC access_token 的 sub（稳定标识）',
  `user_name` varchar(128) DEFAULT NULL COMMENT 'OIDC name / preferred_username',
  `client_id` varchar(128) NOT NULL DEFAULT '' COMMENT '发起下载的 OIDC 客户端',
  `client_ip` varchar(64) NOT NULL DEFAULT '' COMMENT '来源 IP',
  `user_agent` varchar(512) DEFAULT NULL COMMENT '客户端 UA',
  `download_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_app_pkg_dl_msg` (`message_id`),
  KEY `idx_app_pkg_dl_time` (`download_time`),
  KEY `idx_app_pkg_dl_user` (`user_sub`),
  KEY `idx_app_pkg_dl_pkg` (`package_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端安装包下载记录（真实用户）';
