-- =====================================================================
-- 全局 API 限流规则表（设置 - 限流配置）
-- ---------------------------------------------------------------------
-- 说明：
--   1) 本表为「限流规则」的唯一真实源；后端启动时加载到内存缓存，
--      管理端通过 API 增删改后即时刷新缓存（无需重启）。
--   2) 默认无任何规则 = 全局不限流；仅当某请求路径命中 enabled=1 的规则时才限流。
--   3) 限流计数首选 Redis（原子固定窗口，集群一致）；redis.enabled=false 时自动
--      退回到数据库计数表 tbl_api_rate_limit_counter（同样集群一致），无需 Redis。
--   4) 命中内网保留字（name/title/scope/limit/window 等）的字段统一加 dsh_ 前缀。
--   5) 生产环境手动执行本脚本建表（不使用 Flyway）；计数表见 api_rate_limit_counter.sql。
-- =====================================================================

CREATE TABLE IF NOT EXISTS tbl_api_rate_limit (
    id                 BIGINT       NOT NULL AUTO_INCREMENT        COMMENT '主键ID',
    dsh_name           VARCHAR(64)  NOT NULL                       COMMENT '规则名称(如 反馈提交限流)',
    dsh_path_pattern   VARCHAR(128) NOT NULL                       COMMENT 'Ant 风格路径匹配(如 /api/v1/client/feedback/submit 或 /api/v1/client/**)',
    dsh_scope          VARCHAR(16)  NOT NULL DEFAULT 'IP'          COMMENT '限流维度: IP/TOKEN/CLIENT/GLOBAL/API',
    dsh_limit_count    INT          NOT NULL                       COMMENT '窗口内允许的最大请求数',
    dsh_window_seconds INT          NOT NULL                       COMMENT '限流窗口(秒)',
    dsh_enabled        TINYINT(1)   NOT NULL DEFAULT 1             COMMENT '是否启用: 1=启用, 0=停用',
    create_by          VARCHAR(64)  DEFAULT NULL                  COMMENT '创建人',
    update_by          VARCHAR(64)  DEFAULT NULL                  COMMENT '更新人',
    create_time        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    update_time        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dsh_path_pattern (dsh_path_pattern),
    KEY idx_dsh_enabled (dsh_enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局 API 限流规则表';
