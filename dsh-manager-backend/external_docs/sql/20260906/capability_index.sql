-- =====================================================================
-- 插件 / 技能分析：查询性能修复（2026-09-06）
--
-- 背景：
--   1) 所有分析 SQL 的时间过滤原写作 DATE(col) BETWEEN ? AND ?，
--      对索引列套函数导致 idx_install_time / idx_invoke_time 完全失效。
--      本地实测（tbl_plugin_invoke_log 7801 行）：
--        DATE(invoke_time)='2026-09-05'                      → type=ALL   rows=7801
--        invoke_time >= '2026-09-05' AND < '2026-09-06'      → type=range rows=84
--      SQL 已同步改为半开区间（>= start AND < end+1天）。
--   2) 缺少复合索引：明细/分布/TOP10 的典型形态是
--      WHERE status=? AND time BETWEEN ? GROUP BY cap_code，
--      单列索引只能二选一，必然 temporary + filesort 或全索引扫描。
--
-- 适用：已存在 capability 分表的库（新库建表脚本 V9__create_capability.sql 已同步带上这些索引）
-- 版本：MySQL 5.7 兼容（无 CTE / 无 utf8mb4_0900_ai_ci）
-- =====================================================================

-- ---------- 插件 ----------
ALTER TABLE tbl_plugin_install_log
  ADD INDEX idx_time_op  (install_time, ins_op, install_status),
  ADD INDEX idx_cap_time (cap_code, install_time, ins_op, install_status),
  DROP INDEX idx_install_time,
  DROP INDEX idx_cap_code;

ALTER TABLE tbl_plugin_invoke_log
  ADD INDEX idx_time_st  (invoke_time, invoke_status),
  ADD INDEX idx_cap_time (cap_code, invoke_time, invoke_status),
  DROP INDEX idx_invoke_time,
  DROP INDEX idx_cap_code;

-- ---------- 技能 ----------
ALTER TABLE tbl_skill_install_log
  ADD INDEX idx_time_op  (install_time, ins_op, install_status),
  ADD INDEX idx_cap_time (cap_code, install_time, ins_op, install_status),
  DROP INDEX idx_install_time,
  DROP INDEX idx_cap_code;

ALTER TABLE tbl_skill_invoke_log
  ADD INDEX idx_time_st  (invoke_time, invoke_status),
  ADD INDEX idx_cap_time (cap_code, invoke_time, invoke_status),
  DROP INDEX idx_invoke_time,
  DROP INDEX idx_cap_code;

-- idx_tenant_id / idx_client_id / idx_user_id 保留：租户过滤、快照查询、用户去重仍需使用。
-- （租户列已于 2026-09-06 由 tenant 重命名为 tenant_id，见 rename_tenant_column.sql；
--   若目标库尚未执行该重命名，此处索引名仍为 idx_tenant）

-- ---------- 验证（可选） ----------
-- EXPLAIN SELECT COUNT(*) FROM tbl_plugin_invoke_log
--  WHERE invoke_time >= '2026-09-05' AND invoke_time < '2026-09-06';
-- 期望：type=range, key=idx_time_st
