-- 安装事件补「安装元信息」：名称快照、安装规格、实际取包仓库、安装耗时。
--
-- 背景：客户端现在会上报 capName / capVersion / installTime（真实安装时刻），
--   并从 npm（含内网 registry）安装插件。管控端要回答三个新问题：
--     1) 这个 code 装的到底是什么包（cap_code 是能力码，未必等于 npm 包名）；
--     2) 包是从哪个仓库取的（npmmirror / npm 官方 / 内网 registry）；
--     3) 这次安装花了多久（区分「装不上」和「装得太慢」）。
--   这三类信息的载体是事件本身，所以落在两张安装事件表上，不动目录表与统计聚合口径。
--
-- 同时补齐 cap_source：V53 只在 Flyway 环境执行过，手工建库（all_tables.sql 路径）
--   的表可能缺这一列；mapper 的 INSERT 已带 cap_source，缺列会直接报
--   Unknown column，安装事件整条上报失败。这里用条件式 ALTER 兜底，已存在则跳过。
--
-- 【幂等】verify profile 每次启动重跑全部 schema-locations，本脚本必须能连跑 N 次：
--   一律用 information_schema.COLUMNS + PREPARE 条件式 ALTER（MySQL 5.7 无 IF NOT EXISTS），
--   动态 SQL 字符串内不放分号。

-- ===== tbl_plugin_install_log =====

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_install_log' AND COLUMN_NAME = 'cap_name'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_install_log` ADD COLUMN `cap_name` VARCHAR(128) DEFAULT NULL COMMENT ''上报时的名称快照（cap_code 未必等于包名）'' AFTER `cap_code`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_install_log' AND COLUMN_NAME = 'cap_source'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_install_log` ADD COLUMN `cap_source` varchar(16) NOT NULL DEFAULT '''' COMMENT ''来源；LOCAL=本地安装'' AFTER `cap_version`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_install_log' AND COLUMN_NAME = 'package_spec'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_install_log` ADD COLUMN `package_spec` VARCHAR(255) DEFAULT NULL COMMENT ''安装时使用的依赖规格（如 @scope/pkg@1.2.3、file:…、git+https://…）'' AFTER `cap_version`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_install_log' AND COLUMN_NAME = 'registry_url'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_install_log` ADD COLUMN `registry_url` VARCHAR(255) DEFAULT NULL COMMENT ''实际取包的 npm 仓库根地址（空=未指定仓库，走 profile 默认 .npmrc）'' AFTER `package_spec`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_install_log' AND COLUMN_NAME = 'install_duration_ms'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_install_log` ADD COLUMN `install_duration_ms` INT DEFAULT NULL COMMENT ''安装耗时（毫秒，客户端实测）'' AFTER `registry_url`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- ===== tbl_skill_install_log =====
-- 两张表共用一条 INSERT 语句（按 capKind 切表），列必须对称，否则技能安装会报缺列。

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_install_log' AND COLUMN_NAME = 'cap_name'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_install_log` ADD COLUMN `cap_name` VARCHAR(128) DEFAULT NULL COMMENT ''上报时的名称快照（cap_code 未必等于包名）'' AFTER `cap_code`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_install_log' AND COLUMN_NAME = 'cap_source'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_install_log` ADD COLUMN `cap_source` varchar(16) NOT NULL DEFAULT '''' COMMENT ''来源；LOCAL=本地安装'' AFTER `cap_version`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_install_log' AND COLUMN_NAME = 'package_spec'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_install_log` ADD COLUMN `package_spec` VARCHAR(255) DEFAULT NULL COMMENT ''安装时使用的依赖规格（技能通常为空，技能是目录拷贝）'' AFTER `cap_version`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_install_log' AND COLUMN_NAME = 'registry_url'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_install_log` ADD COLUMN `registry_url` VARCHAR(255) DEFAULT NULL COMMENT ''实际取包的 npm 仓库根地址（技能通常为空）'' AFTER `package_spec`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_install_log' AND COLUMN_NAME = 'install_duration_ms'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_install_log` ADD COLUMN `install_duration_ms` INT DEFAULT NULL COMMENT ''安装耗时（毫秒，客户端实测）'' AFTER `registry_url`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;