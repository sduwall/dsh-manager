-- =============================================================================
-- 内部保留字合规改造：命中保留字清单的列统一加 dsh_ 前缀
--
-- 仅需执行一次（ALTER ... CHANGE COLUMN 非幂等，重复执行会报 Unknown column）
-- 执行前请确认应用已发布对应版本（Entity @TableField / Mapper XML 别名已同步）
-- 执行：mysql -h<host> -P<port> -u<user> -p <db> < rename_reserved_columns.sql
--
-- 命中明细（全量扫描 21 张表 × 保留字清单比对结果）：
--   tbl_client_session_report : status                -> dsh_status
--   tbl_track_config          : event                 -> dsh_event
--   tbl_track_events          : type, event, context  -> dsh_type, dsh_event, dsh_context
-- 说明：CHANGE COLUMN 改名后 MySQL 会自动维护索引中的列引用，无需重建索引。
-- =============================================================================

-- 1. tbl_client_session_report.status -> dsh_status（idx_status_heartbeat 自动跟随）
ALTER TABLE `tbl_client_session_report`
  CHANGE COLUMN `status` `dsh_status` VARCHAR(16) NOT NULL DEFAULT 'ONLINE' COMMENT '会话状态：ONLINE/CLOSED/TIMEOUT';

-- 2. tbl_track_config.event -> dsh_event（uk_app_event 自动跟随）
ALTER TABLE `tbl_track_config`
  CHANGE COLUMN `event` `dsh_event` VARCHAR(128) NOT NULL COMMENT '事件名，与上报 event 字段一致（event 为内部保留字，列名加 dsh_ 前缀）';

-- 3. tbl_track_events.type/event/context -> dsh_ 前缀（idx_event_ct 自动跟随）
ALTER TABLE `tbl_track_events`
  CHANGE COLUMN `type`    `dsh_type`    VARCHAR(32)  NOT NULL DEFAULT 'track' COMMENT 'Segment 类型：track/page/identify/screen（type 为内部保留字）',
  CHANGE COLUMN `event`   `dsh_event`   VARCHAR(128) NOT NULL COMMENT '事件名（event 为内部保留字）',
  CHANGE COLUMN `context` `dsh_context` JSON         DEFAULT NULL COMMENT '公共上下文：设备/页面/版本等（context 为内部保留字）';
