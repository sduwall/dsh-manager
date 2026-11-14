-- V21 统计/明细表补齐用户维度索引（按用户统计铺路）。
--
-- 背景：OIDC 打通后，服务端一律用 access_token 覆盖上报的 user_id / user_name，
--   后续看板要按用户维度做过滤与分组。11 张统计/明细表中已有 7 张在原始建表
--   脚本里带 idx_user_id（安装包下载记录走 user_sub 的 idx_app_pkg_dl_user），
--   本脚本只补缺索引的 4 张，不重复建索引、不改任何聚合口径、不加业务列。
--   目录表 tbl_plugin_info / tbl_skill_info 是插件/技能清单，按用户统计应聚合
--   明细表，故不加用户字段。
--
-- 【幂等铁律】verify profile 的 spring.sql.init.mode=always 每次启动重跑全部
--   schema-locations，故：
--     * 用 information_schema.STATISTICS + PREPARE 条件式 ADD INDEX（MySQL 5.7 无 IF NOT EXISTS）
--     * 表或 user_id 列尚不存在时跳过，交给 all_tables.sql 等建表脚本，避免全新空库报错
--     * 动态 SQL 字符串内一律不放分号（ScriptUtils 会按 ';' 切语句）
--     * 不写任何 INSERT / UPDATE 业务数据
--
-- 执行方式：verify profile 由 application-verify.yml 自动执行本脚本；
--   手工建库环境请执行 external_docs/sql/20261114/user_identity_index.sql。

-- ===== tbl_client_session_report_log（会话上报明细，行数最多） =====

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.TABLES
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_client_session_report_log')
  AND EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_client_session_report_log' AND COLUMN_NAME = 'user_id')
  AND NOT EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_client_session_report_log' AND INDEX_NAME = 'idx_user_id'),
  'ALTER TABLE `tbl_client_session_report_log` ADD INDEX `idx_user_id` (`user_id`)',
  'SELECT 1'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- ===== tbl_track_events（原始埋点明细） =====

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.TABLES
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_track_events')
  AND EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_track_events' AND COLUMN_NAME = 'user_id')
  AND NOT EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_track_events' AND INDEX_NAME = 'idx_user_id'),
  'ALTER TABLE `tbl_track_events` ADD INDEX `idx_user_id` (`user_id`)',
  'SELECT 1'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- ===== tbl_plugin_client_usage（插件在用/调用快照） =====

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.TABLES
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_client_usage')
  AND EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_client_usage' AND COLUMN_NAME = 'user_id')
  AND NOT EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_client_usage' AND INDEX_NAME = 'idx_user_id'),
  'ALTER TABLE `tbl_plugin_client_usage` ADD INDEX `idx_user_id` (`user_id`)',
  'SELECT 1'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- ===== tbl_skill_client_usage（技能在用/调用快照） =====

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.TABLES
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_client_usage')
  AND EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_client_usage' AND COLUMN_NAME = 'user_id')
  AND NOT EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_client_usage' AND INDEX_NAME = 'idx_user_id'),
  'ALTER TABLE `tbl_skill_client_usage` ADD INDEX `idx_user_id` (`user_id`)',
  'SELECT 1'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;
