-- V19 客户端安装包分发表。
--
-- 背景：App 主体更新原先只从 Gitee / GitHub Release 的附件下载，管控端的
--   「版本情况」仅是发布说明（tbl_release_note 只存 Markdown），客户端既收不到
--   提醒也拿不到安装包。本表把「管控端上传新版本」变成可下载、可校验的资产。
--
-- 设计：一个版本 + 平台 + 架构只允许一个包（UNIQUE），重复上传覆盖文件与摘要。
--   os / arch 与 Rust std::env::consts 保持一致（windows/macos/linux，x86_64/aarch64）。
--   sha256 由服务端上传时流式计算，客户端下载后强制校验，避免执行被篡改的包。
--   status 与发布说明一致（DRAFT/PUBLISHED/OFFLINE），只有 PUBLISHED 对客户端可见。
--
-- 【幂等铁律】verify profile 的 spring.sql.init.mode=always 每次启动重跑本脚本，
--   故只用 CREATE TABLE IF NOT EXISTS，绝不放 INSERT 之外的破坏性语句。
--   种子数据为空，不需要 INSERT IGNORE。
--
-- 执行方式：verify profile 由 application-verify.yml 自动执行本脚本，
--   dev / prod 手工执行 external_docs/sql/20261108/app_package.sql。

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
