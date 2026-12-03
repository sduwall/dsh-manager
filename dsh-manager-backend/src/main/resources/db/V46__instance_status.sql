-- V46：多实例运行状态
-- 每个后端实例每 15s 覆盖写自己的一行（instance_id 唯一），管控端据此聚合展示；
-- 只保留最近一次快照，历史趋势交给日志/外部监控，表不会随时长膨胀。

CREATE TABLE IF NOT EXISTS `tbl_instance_status` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT,
    `instance_id`    VARCHAR(160) NOT NULL COMMENT '实例标识：主机名:端口',
    `hostname`       VARCHAR(160) NOT NULL DEFAULT '' COMMENT '主机名',
    `ip`             VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '本机 IP（多网卡时取默认路由地址）',
    `port`           INT          NOT NULL DEFAULT 0 COMMENT '实际监听端口',
    `version`        VARCHAR(64)  NOT NULL DEFAULT 'dev' COMMENT '应用版本，用于发现滚动升级卡住',
    `start_time`     DATETIME     NULL COMMENT '进程启动时间，用于识别悄悄重启',
    `heartbeat_time` DATETIME     NOT NULL COMMENT '最近心跳时间，超 60s 视为离线',
    `snapshot_json`  MEDIUMTEXT   NULL COMMENT '最近一次体检快照（SystemStatusVO）',
    `create_time`    DATETIME     NOT NULL COMMENT '首次注册时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_instance` (`instance_id`),
    KEY `idx_heartbeat` (`heartbeat_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='后端实例心跳与运行快照';
