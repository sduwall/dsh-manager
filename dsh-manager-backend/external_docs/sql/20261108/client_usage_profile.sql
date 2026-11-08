-- C3 能力快照：补上「当前环境 / dsh Profile」维度。
--
-- 【dev / prod 手工执行脚本】内容与 db/V18__client_usage_profile.sql 完全同源，
--   可重复执行；执行前建议备份 6 张事实表。
--
-- 【历史数据】升级前落库的行 profile 全为 ''，管控端显示为「未指定」。
--   新版本客户端重新上报一次即生成「web」等独立分组，旧行不会被
--   「清单外归零」清掉（reset 现在按 client_id + profile 限定范围）。
--   确认无需保留旧快照后可手工清理（默认不执行，下面两行保持注释）：
--   -- DELETE FROM tbl_plugin_client_usage WHERE profile = '';
--   -- DELETE FROM tbl_skill_client_usage  WHERE profile = '';
--
-- 背景：tbl_*_client_usage 原唯一键是 (client_id, cap_code)，同一台机器在
--   web / test / prod 等不同 Profile 下上报的快照会互相覆盖，且 upload/used 的
--   「清单外归零」会把另一个 Profile 的在用状态一并清掉，管控端无法区分来源。
--
-- 方案：6 张事实表统一加 profile 列（dsh Profile 名，如 web）：
--   * 两张快照表 tbl_*_client_usage：唯一键改为 (client_id, profile, cap_code)
--   * 四张事件日志表 tbl_*_install_log / tbl_*_invoke_log：仅记录上报时的环境，
--     不建索引、不改聚合分组；默认「全部」时统计口径完全保持现状
--   profile 为 NOT NULL DEFAULT '' 非空，NULL 会让 MySQL 唯一索引失效，
--   空串代表「未指定环境」（历史数据与无环境的埋点）。
--   目录表 tbl_*_info 仍按 cap_code 全局聚合，不加环境列：同名能力跨环境是同一个能力。
--   用户信息 user_id / user_name / tenant_id 六张表原本就有列，无需加列，
--   缺的是客户端上报时没带值（由桌面端 cloud.rs 统一注入 + 设置里可覆盖）。
--
-- 【幂等铁律】verify profile 的 spring.sql.init.mode=always 每次启动重跑全部
--   schema-locations，故本脚本必须能连跑 N 次：
--     * 补列用 information_schema.COLUMNS + PREPARE 条件式 ALTER（MySQL 5.7 无 IF NOT EXISTS）
--     * 换唯一键用 information_schema.STATISTICS 判断是否已含 profile 列
--   动态 SQL 字符串内一律不放分号，ScriptUtils 按 ';' 切分语句时不会切断。
--
-- 执行方式：verify profile 由 application-verify.yml 自动执行本脚本；
--   dev / prod 手工执行 external_docs/sql/20261108/client_usage_profile.sql。

-- ===== tbl_plugin_client_usage =====

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_client_usage' AND COLUMN_NAME = 'profile'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_client_usage` ADD COLUMN `profile` VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''dsh 环境（Profile 名，如 web；空=未指定）'' AFTER `client_ip`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_client_usage'
           AND INDEX_NAME = 'uk_client_cap' AND COLUMN_NAME = 'profile'),
  'SELECT 1',
  IF(
    EXISTS(SELECT 1 FROM information_schema.STATISTICS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_client_usage'
             AND INDEX_NAME = 'uk_client_cap'),
    'ALTER TABLE `tbl_plugin_client_usage` DROP INDEX `uk_client_cap`, ADD UNIQUE KEY `uk_client_cap` (`client_id`,`profile`,`cap_code`)',
    'ALTER TABLE `tbl_plugin_client_usage` ADD UNIQUE KEY `uk_client_cap` (`client_id`,`profile`,`cap_code`)'
  )
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- ===== tbl_skill_client_usage =====

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_client_usage' AND COLUMN_NAME = 'profile'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_client_usage` ADD COLUMN `profile` VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''dsh 环境（Profile 名，如 web；空=未指定）'' AFTER `client_ip`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_client_usage'
           AND INDEX_NAME = 'uk_client_cap' AND COLUMN_NAME = 'profile'),
  'SELECT 1',
  IF(
    EXISTS(SELECT 1 FROM information_schema.STATISTICS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_client_usage'
             AND INDEX_NAME = 'uk_client_cap'),
    'ALTER TABLE `tbl_skill_client_usage` DROP INDEX `uk_client_cap`, ADD UNIQUE KEY `uk_client_cap` (`client_id`,`profile`,`cap_code`)',
    'ALTER TABLE `tbl_skill_client_usage` ADD UNIQUE KEY `uk_client_cap` (`client_id`,`profile`,`cap_code`)'
  )
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

-- ===== 四张事件日志表：只补 profile 列，不改任何索引、不改统计聚合 SQL =====
-- 这些表按 (时间 / cap_code / 租户) 聚合出成功率、次数、趋势、TOP10，
-- 迁移阶段 profile 只作为事实字段留存：不建索引（避免拖慢事件写入），
-- 不加入任何 GROUP BY；后续「安装环境」筛选默认「全部」不传参，统计口径完全保持现状，
-- 只有显式选择环境时才追加等值 WHERE 条件。本脚本不含任何索引 DDL。

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_install_log' AND COLUMN_NAME = 'profile'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_install_log` ADD COLUMN `profile` VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''dsh 环境（Profile 名，如 web；空=未指定）'' AFTER `client_ip`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_invoke_log' AND COLUMN_NAME = 'profile'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_invoke_log` ADD COLUMN `profile` VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''dsh 环境（Profile 名，如 web；空=未指定）'' AFTER `client_ip`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_install_log' AND COLUMN_NAME = 'profile'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_install_log` ADD COLUMN `profile` VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''dsh 环境（Profile 名，如 web；空=未指定）'' AFTER `client_ip`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_invoke_log' AND COLUMN_NAME = 'profile'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_invoke_log` ADD COLUMN `profile` VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''dsh 环境（Profile 名，如 web；空=未指定）'' AFTER `client_ip`'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;
