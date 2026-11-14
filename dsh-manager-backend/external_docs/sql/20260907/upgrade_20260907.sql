-- =============================================================================
-- 客户端管控台 - 增量升级脚本（2026-09-06 → 2026-09-07）
--
-- 合并内容（按节顺序执行）：
--   ① 20260906/rename_tenant_column.sql —— capability 六张表 tenant → tenant_id 重命名
--   ② 20260906/capability_index.sql    —— 分析查询复合索引（idx_time_op / idx_cap_time 等）
--   ③ 20260907 新增 —— stat_date 生成列 + idx_stat_date + idx_cap_code
--      背景：趋势 SQL 原写作 GROUP BY DATE(install_time)，函数套列导致索引分组失效；
--           新增 STORED 生成列 stat_date，SQL 已同步改为 GROUP BY stat_date，
--           配合 idx_stat_date 让按日分组走索引；info 目录表补 cap_code 独立索引供 JOIN 反查。
--   ④ 埋点配置初始化数据 —— 补齐 all_tables.sql 缺失的
--      tbl_track_config / tbl_track_consumer_offset 初始行（12 条事件配置 + 2 条消费位点）
--
-- 适用环境（重要）：
--   【老库】列名仍为 tenant、索引仍为旧名（idx_install_time/idx_invoke_time/idx_cap_code 单列）
--           → ①~④ 全量执行
--   【已执行过 20260906 的库】→ ①、② 会报错（Unknown column 'tenant' / 索引不存在），
--          属预期，直接从 ③ 开始执行
--   【新库】用 all_tables.sql 全量建表（已含 ①~③ 最终态）→ 只需执行 ④
--
-- 兼容性：MySQL 5.7.28+（STORED 生成列 5.7 起支持；无 CTE / 无 utf8mb4_0900_ai_ci）
-- 幂等性：①~③ ALTER 不可重跑（重复执行报列/索引已存在，属预期）；
--         ④ INSERT 均 ON DUPLICATE KEY，可重复执行
-- 执行方式：
--   docker exec -i mysql8 mysql -uroot -p"$DSH_DB_PASSWORD" --default-character-set=utf8mb4 testdb \
--     < external_docs/sql/20260907/upgrade_20260907.sql
-- =============================================================================

-- =============================================================================
-- ① capability 六张表：租户列 tenant -> tenant_id 重命名
--    （仅老库执行；新库 / 已执行过 20260906/rename_tenant_column.sql 的库跳过本段）
-- =============================================================================

ALTER TABLE tbl_plugin_install_log
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';
ALTER TABLE tbl_plugin_install_log
    RENAME INDEX idx_tenant TO idx_tenant_id;

ALTER TABLE tbl_plugin_invoke_log
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';
ALTER TABLE tbl_plugin_invoke_log
    RENAME INDEX idx_tenant TO idx_tenant_id;

ALTER TABLE tbl_skill_install_log
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';
ALTER TABLE tbl_skill_install_log
    RENAME INDEX idx_tenant TO idx_tenant_id;

ALTER TABLE tbl_skill_invoke_log
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';
ALTER TABLE tbl_skill_invoke_log
    RENAME INDEX idx_tenant TO idx_tenant_id;

-- 以下两表无 idx_tenant 索引（查询走 uk_client_cap），只改列名
ALTER TABLE tbl_plugin_client_usage
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';
ALTER TABLE tbl_skill_client_usage
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';

-- =============================================================================
-- ② 插件 / 技能分析：查询复合索引（仅老库执行；已执行过 20260906/capability_index.sql 的库跳过本段）
--
-- 背景：所有分析 SQL 的时间过滤为半开区间（>= start AND < end+1天），
--       明细/分布/TOP10 的典型形态是 WHERE time BETWEEN ? GROUP BY cap_code，
--       单列索引只能二选一，必然 temporary + filesort 或全索引扫描。
-- =============================================================================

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

-- =============================================================================
-- ③ 20260907 新增：stat_date 生成列 + idx_stat_date + info 表 idx_cap_code
--    （老库在 ①② 之后执行；已执行过 20260906 的库直接从本段开始；重复执行会报列/索引已存在）
--
-- 背景：趋势 SQL 的 GROUP BY DATE(install_time) 对时间列套函数，索引分组失效；
--       本段新增 STORED 生成列 stat_date（= DATE(install_time)，自动维护，无需改写入逻辑），
--       mapper SQL 已同步改为 GROUP BY stat_date，按日分组可走 idx_stat_date。
-- =============================================================================

-- ---------- 插件：安装/卸载日志 ----------
ALTER TABLE tbl_plugin_install_log
  ADD COLUMN stat_date DATE GENERATED ALWAYS AS (DATE(install_time)) STORED,
  ADD KEY idx_stat_date (stat_date, ins_op, install_status);

-- ---------- 插件：调用日志 ----------
ALTER TABLE tbl_plugin_invoke_log
  ADD COLUMN stat_date DATE GENERATED ALWAYS AS (DATE(invoke_time)) STORED,
  ADD KEY idx_stat_date (stat_date, invoke_status);

-- ---------- 技能：安装/卸载日志 ----------
ALTER TABLE tbl_skill_install_log
  ADD COLUMN stat_date DATE GENERATED ALWAYS AS (DATE(install_time)) STORED,
  ADD KEY idx_stat_date (stat_date, ins_op, install_status);

-- ---------- 技能：调用日志 ----------
ALTER TABLE tbl_skill_invoke_log
  ADD COLUMN stat_date DATE GENERATED ALWAYS AS (DATE(invoke_time)) STORED,
  ADD KEY idx_stat_date (stat_date, invoke_status);

-- ---------- 目录表：cap_code 独立索引（JOIN 反查 / 防御目录增长） ----------
ALTER TABLE tbl_plugin_info
  ADD KEY idx_cap_code (cap_code);
ALTER TABLE tbl_skill_info
  ADD KEY idx_cap_code (cap_code);

-- =============================================================================
-- ④ 埋点配置初始化数据（补齐 all_tables.sql 缺失；可重复执行）
--    对应建表：20260902/track_tables.sql（tbl_track_config / tbl_track_consumer_offset）
-- =============================================================================

-- 业务消费任务位点（断点续消费，每个业务消费任务一行）
INSERT INTO `tbl_track_consumer_offset` (`consumer_name`, `last_read_id`, `remark`)
VALUES ('capability_dashboard', 0, '技能/插件埋点解析入库任务（写回 tbl_plugin_*/tbl_skill_*）'),
       ('feedback_collect', 0, '用户反馈埋点解析入库任务（写回 tbl_feedback）')
ON DUPLICATE KEY UPDATE `remark` = VALUES(`remark`);

-- 默认埋点配置（事件开关/采样率/维度白名单）
INSERT INTO `tbl_track_config` (`app_id`, `dsh_event`, `event_desc`, `enabled`, `sample_rate`, `allow_dimensions`)
VALUES
    ('dsh-client', 'user_feedback', '用户反馈提交', 1, 1.0000,
     JSON_ARRAY('rating', 'content', 'issueTypes', 'contact', 'clientVersion', 'envInfo', 'department')),
    ('dsh-client', 'plugin_market_install', '插件市场插件安装', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion', 'installStatus')),
    ('dsh-client', 'plugin_market_uninstall', '插件市场插件卸载', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion')),
    ('dsh-client', 'plugin_market_invoke', '插件市场插件调用', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion', 'invokeStatus', 'durationMs', 'responseCode')),
    ('dsh-client', 'skillhub_skill_install', 'skillhub技能安装', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion', 'installStatus')),
    ('dsh-client', 'skillhub_skill_uninstall', 'skillhub技能卸载', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion')),
    ('dsh-client', 'skillhub_skill_invoke', 'skillhub技能调用', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion', 'invokeStatus', 'durationMs', 'responseCode')),
    ('dsh-client', 'local_plugin_upload', '本地插件上传', 1, 1.0000,
     JSON_ARRAY('capName', 'capVersion', 'capDesc')),
    ('dsh-client', 'local_skill_upload', '本地技能上传', 1, 1.0000,
     JSON_ARRAY('capName', 'capVersion', 'capDesc')),
    ('dsh-client', 'plugin_install_detail', '插件安装详情', 1, 1.0000,
     JSON_ARRAY('capNames')),
    ('dsh-client', 'skill_install_detail', '技能安装详情', 1, 1.0000,
     JSON_ARRAY('capNames')),
    ('dsh-client', 'client_app_download', '客户端下载量', 1, 1.0000,
     JSON_ARRAY('version'))
ON DUPLICATE KEY UPDATE `event_desc` = VALUES(`event_desc`), `allow_dimensions` = VALUES(`allow_dimensions`);

-- =============================================================================
-- 校验（执行后自检）
--   1) stat_date 生成列应存在 4 张日志表；
--   2) idx_cap_code 应存在 2 张 info 表；
--   3) tbl_track_config 应有 12 行、tbl_track_consumer_offset 应有 2 行。
-- =============================================================================
-- SELECT TABLE_NAME FROM information_schema.COLUMNS
--  WHERE TABLE_SCHEMA = DATABASE() AND COLUMN_NAME = 'stat_date'
--    AND TABLE_NAME IN ('tbl_plugin_install_log','tbl_plugin_invoke_log',
--                       'tbl_skill_install_log','tbl_skill_invoke_log')
--    ORDER BY TABLE_NAME;
-- SELECT TABLE_NAME FROM information_schema.STATISTICS
--  WHERE TABLE_SCHEMA = DATABASE() AND INDEX_NAME = 'idx_cap_code'
--    AND TABLE_NAME IN ('tbl_plugin_info','tbl_skill_info')
--    ORDER BY TABLE_NAME;
-- SELECT (SELECT COUNT(*) FROM tbl_track_config)            AS track_config_rows,
--        (SELECT COUNT(*) FROM tbl_track_consumer_offset)   AS consumer_offset_rows;
-- =============================================================================
