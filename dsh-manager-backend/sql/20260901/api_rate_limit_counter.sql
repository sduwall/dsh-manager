-- =====================================================================
-- API 限流计数表（20260901，手动建表，不使用 Flyway）
-- 用途：redis.enabled=false 环境下，限流计数退回到数据库（集群一致、无需 Redis）。
-- 计数方式：固定窗口。主键 (scope_key, bucket_start) 保证同一窗口的
--          INSERT ... ON DUPLICATE KEY UPDATE cnt=cnt+1 原子自增（InnoDB 行锁）。
-- 说明：
--   1) scope_key = 限流键(规则ID + 维度值 + API路径)，最长 512 字符；
--   2) bucket_start = 固定窗口起始(epoch 秒，已按窗口对齐)；
--   3) window_seconds 仅用于清理判定（窗口完全过期 + 60s 余量后删除）；
--   4) 表名以 tbl_ 为前缀（内网建表规范）。
-- =====================================================================

CREATE TABLE IF NOT EXISTS tbl_api_rate_limit_counter (
    scope_key     VARCHAR(512) NOT NULL                COMMENT '限流计数键(规则ID+维度值+API路径)',
    bucket_start   BIGINT       NOT NULL                COMMENT '固定窗口起始(epoch秒, 已按窗口对齐)',
    window_seconds INT          NOT NULL                COMMENT '窗口秒数(用于清理判定)',
    cnt            INT          NOT NULL DEFAULT 0      COMMENT '窗口内计数',
    PRIMARY KEY (scope_key, bucket_start),
    KEY idx_bucket_start (bucket_start)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='API 限流计数表(DB 降级实现, redis.enabled=false 时使用)';
