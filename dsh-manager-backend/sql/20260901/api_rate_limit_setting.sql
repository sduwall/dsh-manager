-- ============================================================
-- 全局限流兜底设置（单行 id=1）
-- Redis 不可用时的兜底计数器类型(fallback)与集群机器数(node-count)
-- 由管理端前端实时修改并落库，各实例经内存缓存 + Redis 广播 + 15s 轮询感知
-- 表名必须 tbl_ 前缀；列名沿用本模块 dsh_ 前缀约定
-- ============================================================

CREATE TABLE IF NOT EXISTS tbl_api_rate_limit_setting (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '单行配置固定主键',
  dsh_fallback   VARCHAR(16)  NOT NULL DEFAULT 'DB'   COMMENT '兜底计数器类型: DB / LOCAL',
  dsh_node_count INT          NOT NULL DEFAULT 1      COMMENT '本地兜底(LOCAL)时的集群机器个数',
  create_time    DATETIME     DEFAULT CURRENT_TIMESTAMP,
  update_time    DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局限流兜底设置(单行)';

-- 初始化单行：如已存在(id=1)则跳过，避免报错
INSERT INTO tbl_api_rate_limit_setting (id, dsh_fallback, dsh_node_count)
VALUES (1, 'DB', 1)
ON DUPLICATE KEY UPDATE dsh_fallback = dsh_fallback;
