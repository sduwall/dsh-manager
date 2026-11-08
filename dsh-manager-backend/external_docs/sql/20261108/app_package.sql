-- 客户端安装包分发表（dev / prod 手工执行）。
--
-- 与 src/main/resources/db/V19__app_package.sql 同源。verify profile 由 Spring 自动
-- 执行 V19，dev / prod 不启用 spring.sql.init.mode=always，需手工执行本脚本。
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS），不会覆盖已有发布数据。

CREATE TABLE IF NOT EXISTS `tbl_app_package` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `dsh_version` varchar(32) NOT NULL COMMENT '版本号，如 0.0.6',
  `os` varchar(16) NOT NULL COMMENT 'windows/macos/linux',
  `arch` varchar(16) NOT NULL DEFAULT '' COMMENT 'x86_64/aarch64/universal，空串表示通用包',
  `file_name` varchar(255) NOT NULL COMMENT '原始文件名，保留真实安装后缀',
  `storage_path` varchar(512) NOT NULL COMMENT '服务端落盘路径',
  `file_size` bigint(20) NOT NULL DEFAULT '0' COMMENT '文件字节数',
  `sha256` char(64) NOT NULL DEFAULT '' COMMENT '上传时流式计算的包摘要',
  `dsh_status` varchar(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/OFFLINE',
  `notes` varchar(2000) DEFAULT NULL COMMENT '本次更新说明',
  `mandatory` tinyint(4) NOT NULL DEFAULT '0' COMMENT '是否强制更新',
  `create_by` varchar(64) DEFAULT NULL COMMENT '上传人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_app_pkg` (`dsh_version`,`os`,`arch`),
  KEY `idx_status_platform` (`dsh_status`,`os`,`arch`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端安装包分发（按版本与平台）';
