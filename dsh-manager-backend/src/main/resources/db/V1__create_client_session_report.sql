-- =====================================================================
-- V1: 会话主表 tbl_client_session_report
-- 对应需求 7.1；支撑实时监控与统计（汇总 upsert）
-- =====================================================================

DROP TABLE IF EXISTS tbl_client_session_report;

CREATE TABLE tbl_client_session_report (
    id                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    client_id           VARCHAR(64)  NOT NULL                COMMENT '客户端唯一标识(硬件MAC地址)',
    api_key             VARCHAR(128) DEFAULT NULL            COMMENT '上报携带的API Key(审计/追溯,不参与鉴权)',
    user_id             VARCHAR(64)  DEFAULT NULL            COMMENT '用户ID',
    user_name           VARCHAR(128) DEFAULT NULL            COMMENT '用户名',
    department          VARCHAR(128) DEFAULT NULL            COMMENT '部门',
    tenant_id           VARCHAR(64)  DEFAULT NULL            COMMENT '租户ID',
    user_ip             VARCHAR(45)  DEFAULT NULL            COMMENT '用户IP(IPv4/IPv6,支持IPv6最长45字符)',
    client_version      VARCHAR(32)  NOT NULL                COMMENT '客户端版本号',
    login_time          DATETIME     NOT NULL                COMMENT '客户端登录时间',
    close_time          DATETIME     DEFAULT NULL            COMMENT '客户端关闭时间;为空表示在线',
    online_duration     BIGINT       NOT NULL DEFAULT 0      COMMENT '在线时长(秒)',
    exception_info      TEXT         DEFAULT NULL            COMMENT '异常信息',
    dsh_status          VARCHAR(16)  NOT NULL DEFAULT 'ONLINE' COMMENT '会话状态: ONLINE/CLOSED/TIMEOUT',
    last_heartbeat_time DATETIME     DEFAULT NULL            COMMENT '最后心跳时间',
    report_time         DATETIME     NOT NULL                COMMENT '最后一次上报时间',
    create_time         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    update_time         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_client_login (client_id, login_time),
    KEY idx_status_heartbeat (dsh_status, last_heartbeat_time),
    KEY idx_client_id (client_id),
    KEY idx_user_id (user_id),
    KEY idx_tenant_id (tenant_id),
    KEY idx_user_ip (user_ip),
    KEY idx_login_time (login_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端会话主表(汇总)';
