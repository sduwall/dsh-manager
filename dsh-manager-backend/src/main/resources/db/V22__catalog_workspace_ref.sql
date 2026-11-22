-- V22：为市场目录条目增加「工作台引用标识」entry_id。
--
-- 背景：工作台（tbl_workspace）的 plugin_ids 存的是 cordis entry id（如 web-app、
-- tool-bash），skills 存的是技能目录名（如 voice-review）；它们与目录的能力码
-- cap_code（如 dsh-wall-notifier）是**三套不同标识**，不能混用。为了让管控端
-- 「工作台管理」能从能力目录里勾选插件/技能，目录条目需要一个可被工作台消费
-- 的引用标识：
--   * PLUGIN 条目 -> entry_id = cordis entry id（如 web-app）
--   * SKILL  条目 -> entry_id = 技能目录名（如 voice-review）
-- 工作台勾选后把 entry_id 写入 plugin_ids / skills，编辑时按 entry_id 回显。
--
-- 幂等性：老库用 information_schema 判断 + PREPARE 条件式补列，可重复执行；
-- 全新库由本脚本补列（不在 V13 CREATE TABLE 中重复声明，避免两处漂移）。
-- 该列默认空字符串：空表示尚未关联工作台标识，前端勾选时置灰并提示先补充。

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_catalog' AND COLUMN_NAME = 'entry_id'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_catalog ADD COLUMN entry_id VARCHAR(64) DEFAULT '''' COMMENT ''工作台引用标识：PLUGIN=cordis entry id，SKILL=技能目录名；空=未关联'' AFTER cap_code'
);
PREPARE ddl_stmt FROM @ddl;
EXECUTE ddl_stmt;
DEALLOCATE PREPARE ddl_stmt;
