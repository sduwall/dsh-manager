-- =====================================================================
-- 客户端管控台 - 生产上线建表脚本
-- 版本：20260820
-- 数据库：MySQL 8.0（InnoDB / utf8mb4）
-- 说明：
--   1) 生产库首次部署执行本脚本；已存在的环境请见文末"增量变更"。
--   2) 明细表按月 RANGE 分区，初始分区需按**上线当月**调整
--      （本脚本以 2026-08 为例：p_202608/p_202609/p_max）；
--      上线后由服务端"分区维护定时任务"自动预建未来分区并清理超期分区。
--   3) client_id 为客户端硬件 MAC 地址（如 AA-BB-CC-DD-EE-FF），
--      uk_client_login 保证硬件 ID 唯一。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 会话主表 tbl_client_session_report（汇总 upsert，支撑实时监控/统计）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tbl_client_session_report (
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

-- ---------------------------------------------------------------------
-- 2. 上报明细日志表 tbl_client_session_report_log（追加，按月 RANGE 分区）
-- ---------------------------------------------------------------------
-- 上线时请将下方分区按当前月份调整，例如上线为 2026-09 月：
--   PARTITION p_202609 VALUES LESS THAN (TO_DAYS('2026-10-01')),
--   PARTITION p_202610 VALUES LESS THAN (TO_DAYS('2026-11-01')),
--   PARTITION p_max    VALUES LESS THAN MAXVALUE
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tbl_client_session_report_log (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '日志主键ID',
    session_id      BIGINT       DEFAULT NULL            COMMENT '关联会话主表ID(tbl_client_session_report.id)',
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
    KEY idx_create_time (create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端上报明细日志'
PARTITION BY RANGE (TO_DAYS(create_time)) (
    PARTITION p_202608 VALUES LESS THAN (TO_DAYS('2026-09-01')),
    PARTITION p_202609 VALUES LESS THAN (TO_DAYS('2026-10-01')),
    PARTITION p_max    VALUES LESS THAN MAXVALUE
);

-- ---------------------------------------------------------------------
-- 3. 模型信息表 tbl_model_info（显示模型 ↔ 真实模型映射 + 生效时间区间）
-- ---------------------------------------------------------------------
-- effective_periods 存"每天生效的小时区间"，逗号分隔的 "startHour-endHour"
-- （左闭右开，startHour 取 0~23，endHour 取 1~24），如 "1-4,10-15" 表示每天
-- 1:00~3:59 与 10:00~14:59 生效（4 点、15 点起不生效）；为空表示全天生效。
-- is_enabled 为逻辑删除标记(1=有效,0=已删除)。
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tbl_model_info (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    display_model_id  VARCHAR(128) NOT NULL                COMMENT '显示模型ID(对外暴露给客户端)',
    real_model_id     VARCHAR(128) NOT NULL                COMMENT '真实模型ID(实际路由到的模型)',
    model_type        VARCHAR(32)  DEFAULT NULL            COMMENT '模型类型(如 文本/多模态)',
    effective_periods VARCHAR(255) DEFAULT NULL            COMMENT '生效时间区间(每天小时,左闭右开,逗号分隔如 1-4,10-15;空=全天)',
    remark            VARCHAR(512) DEFAULT NULL            COMMENT '备注',
    is_enabled        TINYINT(1)   NOT NULL DEFAULT 1      COMMENT '逻辑删除标记: 1=有效, 0=已删除',
    create_by         VARCHAR(64)  DEFAULT NULL            COMMENT '创建人',
    update_by         VARCHAR(64)  DEFAULT NULL            COMMENT '更新人',
    create_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    update_time       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (id),
    KEY idx_display_model_id (display_model_id),
    KEY idx_real_model_id (real_model_id),
    KEY idx_enabled_create (is_enabled, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模型信息表(显示模型与真实模型映射)';

-- =====================================================================
-- 增量变更（仅当已存在旧表、需要平滑升级时执行，跳过已存在列）
-- =====================================================================
-- ALTER TABLE tbl_client_session_report
--     ADD COLUMN api_key VARCHAR(128) DEFAULT NULL COMMENT '上报携带的API Key(审计/追溯)' AFTER client_id;
-- ALTER TABLE tbl_client_session_report_log
--     ADD COLUMN api_key VARCHAR(128) DEFAULT NULL COMMENT '上报携带的API Key(审计/追溯)' AFTER client_id;
-- ALTER TABLE tbl_model_info
--     ADD COLUMN model_type VARCHAR(32) DEFAULT NULL COMMENT '模型类型(如 文本/多模态)' AFTER real_model_id;
