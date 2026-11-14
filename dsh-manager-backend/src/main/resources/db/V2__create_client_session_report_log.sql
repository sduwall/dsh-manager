-- =====================================================================
-- V2: 上报明细日志表 tbl_client_session_report_log
-- 对应需求 7.2；追加表，按 create_time 月度 RANGE 分区
-- 主键 (id, create_time)：分区键必须包含在唯一键中
-- 初始分区：p_202608 / p_202609 / p_max（兜底）
-- =====================================================================

DROP TABLE IF EXISTS tbl_client_session_report_log;

CREATE TABLE tbl_client_session_report_log (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '日志主键ID',
    session_id      BIGINT       DEFAULT NULL            COMMENT '关联会话主表ID(client_session_report.id)',
    report_type     VARCHAR(16)  NOT NULL                COMMENT '上报类型: LOGIN/HEARTBEAT/CLOSE/TIMEOUT',
    client_id       VARCHAR(64)  NOT NULL                COMMENT '客户端唯一标识(硬件MAC地址)',
    api_key         VARCHAR(128) DEFAULT NULL            COMMENT '上报携带的API Key(审计/追溯,不参与鉴权)',
    user_id         VARCHAR(64)  DEFAULT NULL            COMMENT '用户ID',
    user_name       VARCHAR(128) DEFAULT NULL            COMMENT '用户名',
    department      VARCHAR(128) DEFAULT NULL            COMMENT '部门',
    tenant_id       VARCHAR(64)  DEFAULT NULL            COMMENT '租户ID',
    user_ip         VARCHAR(45)  DEFAULT NULL            COMMENT '用户IP(本次上报携带)',
    client_version  VARCHAR(32)  DEFAULT NULL            COMMENT '客户端版本号',
    login_time      DATETIME     DEFAULT NULL            COMMENT '客户端登录时间',
    close_time      DATETIME     DEFAULT NULL            COMMENT '客户端关闭时间(仅CLOSE)',
    online_duration BIGINT       DEFAULT NULL            COMMENT '在线时长(秒)',
    exception_info  TEXT         DEFAULT NULL            COMMENT '异常信息(仅CLOSE可能携带)',
    report_time     DATETIME     DEFAULT NULL            COMMENT '客户端上报时间',
    server_time     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '服务端接收时间',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间(分区键)',
    PRIMARY KEY (id, create_time),
    KEY idx_client_login (client_id, login_time),
    KEY idx_create_time (create_time),
    KEY idx_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端上报明细日志'
PARTITION BY RANGE (TO_DAYS(create_time)) (
    PARTITION p_202608 VALUES LESS THAN (TO_DAYS('2026-09-01')),
    PARTITION p_202609 VALUES LESS THAN (TO_DAYS('2026-10-01')),
    PARTITION p_max    VALUES LESS THAN MAXVALUE
);
