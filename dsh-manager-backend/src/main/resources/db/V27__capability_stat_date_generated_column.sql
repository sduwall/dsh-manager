-- =====================================================================
-- V27: 能力分析四张事件日志表补 stat_date 生成列 + idx_stat_date 索引
--
-- 背景：
--   能力分析的趋势 SQL 原写作 GROUP BY DATE(install_time)，对时间列套函数导致
--   索引分组失效、数据量大时扫描成本高。2026-09-07 的手工升级脚本
--   （external_docs/sql/20260907/upgrade_20260907.sql）已把 Mapper 改成
--   GROUP BY stat_date，并引入 STORED 生成列 stat_date = DATE(对应时间列)，
--   由数据库自动维护、无需改任何写入逻辑，配合 idx_stat_date 让按日分组走索引。
--
-- 为什么现在补这个迁移：
--   此前该 DDL 只存在于 external_docs/sql 的手工脚本里，没有进入 Flyway 迁移链，
--   导致「用 Flyway 建库 / 只跑过 db/V*.sql」的环境里四张表都缺 stat_date 列，
--   趋势类接口（安装趋势 / 使用趋势 / 单条明细的每日趋势）必然报
--   Unknown column 'l.stat_date'。all_tables.sql（全新环境）本就含该列，
--   但增量环境与 Flyway 环境不一致。
--
-- 兼容性：
--   MySQL 5.7 不支持 ADD COLUMN IF NOT EXISTS，这里用
--   information_schema 判断 + PREPARE 动态执行，重复运行安全（幂等）。
--   生成列语法为 MySQL 5.7+ 标准；本地库为 MySQL 5.7.28，实测可用。
--
-- 影响范围：
--   仅新增列与索引，不改动既有列、不改写历史数据、不影响现有写入路径
--   （stat_date 由 MySQL 根据时间列自动计算）。
-- =====================================================================

-- ---------- 插件：安装/卸载日志 ----------
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_install_log'
           AND COLUMN_NAME = 'stat_date'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_install_log
     ADD COLUMN stat_date DATE GENERATED ALWAYS AS (DATE(install_time)) STORED'
);
PREPARE cap_stat_date_stmt1 FROM @ddl;
EXECUTE cap_stat_date_stmt1;
DEALLOCATE PREPARE cap_stat_date_stmt1;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_install_log'
           AND INDEX_NAME = 'idx_stat_date'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_install_log ADD KEY idx_stat_date (stat_date, ins_op, install_status)'
);
PREPARE cap_stat_date_stmt2 FROM @ddl;
EXECUTE cap_stat_date_stmt2;
DEALLOCATE PREPARE cap_stat_date_stmt2;

-- ---------- 插件：调用日志 ----------
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_invoke_log'
           AND COLUMN_NAME = 'stat_date'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_invoke_log
     ADD COLUMN stat_date DATE GENERATED ALWAYS AS (DATE(invoke_time)) STORED'
);
PREPARE cap_stat_date_stmt3 FROM @ddl;
EXECUTE cap_stat_date_stmt3;
DEALLOCATE PREPARE cap_stat_date_stmt3;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_invoke_log'
           AND INDEX_NAME = 'idx_stat_date'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_invoke_log ADD KEY idx_stat_date (stat_date, invoke_status)'
);
PREPARE cap_stat_date_stmt4 FROM @ddl;
EXECUTE cap_stat_date_stmt4;
DEALLOCATE PREPARE cap_stat_date_stmt4;

-- ---------- 技能：安装/卸载日志 ----------
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_install_log'
           AND COLUMN_NAME = 'stat_date'),
  'SELECT 1',
  'ALTER TABLE tbl_skill_install_log
     ADD COLUMN stat_date DATE GENERATED ALWAYS AS (DATE(install_time)) STORED'
);
PREPARE cap_stat_date_stmt5 FROM @ddl;
EXECUTE cap_stat_date_stmt5;
DEALLOCATE PREPARE cap_stat_date_stmt5;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_install_log'
           AND INDEX_NAME = 'idx_stat_date'),
  'SELECT 1',
  'ALTER TABLE tbl_skill_install_log ADD KEY idx_stat_date (stat_date, ins_op, install_status)'
);
PREPARE cap_stat_date_stmt6 FROM @ddl;
EXECUTE cap_stat_date_stmt6;
DEALLOCATE PREPARE cap_stat_date_stmt6;

-- ---------- 技能：调用日志 ----------
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_invoke_log'
           AND COLUMN_NAME = 'stat_date'),
  'SELECT 1',
  'ALTER TABLE tbl_skill_invoke_log
     ADD COLUMN stat_date DATE GENERATED ALWAYS AS (DATE(invoke_time)) STORED'
);
PREPARE cap_stat_date_stmt7 FROM @ddl;
EXECUTE cap_stat_date_stmt7;
DEALLOCATE PREPARE cap_stat_date_stmt7;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_invoke_log'
           AND INDEX_NAME = 'idx_stat_date'),
  'SELECT 1',
  'ALTER TABLE tbl_skill_invoke_log ADD KEY idx_stat_date (stat_date, invoke_status)'
);
PREPARE cap_stat_date_stmt8 FROM @ddl;
EXECUTE cap_stat_date_stmt8;
DEALLOCATE PREPARE cap_stat_date_stmt8;
