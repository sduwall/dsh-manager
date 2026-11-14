-- =====================================================================
-- 补齐迁移脚本中缺失的表（v11）
-- V1-V10 未覆盖以下 6 张表，应用启动后相关模块会因「表不存在」报 SQLSyntaxError。
-- 本脚本保证：限流配置、限流计数、埋点配置/明细/消费位点 全部可用。
-- 所有列名避开 MySQL 保留字：type/event/context 加 dsh_ 前缀（与 mapper XML 别名一致）。
-- =====================================================================

-- 0) 限流 DB 兜底计数表（redis.enabled=false 时 DbRateCounter 使用）
--    联合主键 (scope_key, bucket_start) 支撑 INSERT ... ON DUPLICATE KEY UPDATE 原子自增
CREATE TABLE IF NOT EXISTS tbl_api_rate_limit_counter (
  scope_key      VARCHAR(255) NOT NULL COMMENT '限流计数键(维度)',
  bucket_start   BIGINT       NOT NULL COMMENT '窗口起始 epoch 秒',
  window_seconds INT          NOT NULL COMMENT '限流窗口(秒)',
  cnt            INT          NOT NULL DEFAULT 1 COMMENT '当前窗口计数',
  create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (scope_key, bucket_start),
  KEY idx_bucket (bucket_start)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='API 限流 DB 兜底计数(固定窗口)';

-- 1) 全局 API 限流规则（tbl_api_rate_limit）
CREATE TABLE IF NOT EXISTS tbl_api_rate_limit (
  id                BIGINT       NOT NULL AUTO_INCREMENT,
  dsh_name          VARCHAR(128) NOT NULL COMMENT '规则名称',
  dsh_path_pattern  VARCHAR(255) NOT NULL COMMENT 'Ant 风格路径匹配',
  dsh_scope         VARCHAR(16)  NOT NULL COMMENT '限流维度 IP/TOKEN/CLIENT/GLOBAL',
  dsh_limit_count   INT          NOT NULL COMMENT '窗口内最大请求数',
  dsh_window_seconds INT        NOT NULL COMMENT '限流窗口(秒)',
  dsh_enabled       INT          NOT NULL DEFAULT 1 COMMENT '1-启用 0-停用',
  create_by         VARCHAR(64)  DEFAULT NULL,
  update_by         VARCHAR(64)  DEFAULT NULL,
  create_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_path (dsh_path_pattern)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局 API 限流规则';

-- 2) 全局限流兜底设置（单行，id 固定 1；首次由 RateLimitSettingCache.init 自动播种）
CREATE TABLE IF NOT EXISTS tbl_api_rate_limit_setting (
  id            BIGINT      NOT NULL COMMENT '单行配置固定主键=1',
  dsh_fallback  VARCHAR(16) NOT NULL DEFAULT 'DB' COMMENT 'DB/LOCAL',
  dsh_node_count INT       NOT NULL DEFAULT 1 COMMENT 'LOCAL 时集群机器数',
  create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局限流兜底设置(单行)';

-- 3) 埋点事件配置（SDK 按 appId 拉取；tbl_track_config）
CREATE TABLE IF NOT EXISTS tbl_track_config (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  app_id          VARCHAR(64)  NOT NULL COMMENT '应用标识',
  dsh_event       VARCHAR(128) NOT NULL COMMENT '事件名(与上报 event 一致)',
  event_desc      VARCHAR(255) DEFAULT NULL COMMENT '事件中文说明',
  enabled         INT          NOT NULL DEFAULT 1 COMMENT '1-采集 0-关闭',
  sample_rate     DECIMAL(4,3) DEFAULT NULL COMMENT '采样率[0,1]',
  allow_dimensions TEXT        DEFAULT NULL COMMENT '维度白名单(JSON)',
  remark          VARCHAR(255) DEFAULT NULL,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_app_event (app_id, dsh_event)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点事件配置';

-- 4) 原始埋点明细（只追加；列名与 TrackEventMapper.xml 别名严格对应）
CREATE TABLE IF NOT EXISTS tbl_track_events (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  message_id    VARCHAR(64)  NOT NULL COMMENT '客户端 UUID 幂等键',
  dsh_type      VARCHAR(32)  DEFAULT NULL COMMENT 'Segment 类型 track/page/identify/screen',
  entry_key     VARCHAR(128) NOT NULL COMMENT '事件名(entry_key，原 event)',
  app_id        VARCHAR(64)  DEFAULT NULL,
  user_id       VARCHAR(64)  DEFAULT NULL,
  user_name     VARCHAR(64)  DEFAULT NULL,
  tenant_id     VARCHAR(64)  DEFAULT NULL,
  tenant_name   VARCHAR(128) DEFAULT NULL,
  client_id     VARCHAR(64)  NOT NULL COMMENT '客户端机器标识',
  client_ip     VARCHAR(64)  NOT NULL COMMENT '客户端 IP',
  anonymous_id  VARCHAR(64)  DEFAULT NULL,
  event_time    DATETIME     DEFAULT NULL COMMENT '客户端事件发生时间',
  dsh_context   JSON         DEFAULT NULL COMMENT '公共上下文',
  properties    JSON         DEFAULT NULL COMMENT '业务自定义维度',
  create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_msg_id (message_id),
  KEY idx_create_time (create_time),
  KEY idx_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='原始埋点明细';

-- 5) 埋点消费位点（断点续消费；tbl_track_consumer_offset）
CREATE TABLE IF NOT EXISTS tbl_track_consumer_offset (
  consumer_name VARCHAR(64) NOT NULL COMMENT '消费者名',
  last_read_id  BIGINT      NOT NULL DEFAULT 0 COMMENT '已消费位点',
  last_run_time DATETIME    DEFAULT NULL COMMENT '最近一次消费时间',
  update_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (consumer_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点消费位点';
