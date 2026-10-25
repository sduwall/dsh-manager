-- =====================================================================
-- V5: 意见反馈表 tbl_feedback
-- 支撑【设置 - 意见反馈】模块：5 档星级评分 + 建议文本 + 环境信息落库
-- 说明：
--   1) fingerprint 为前端生成的幂等键（一次弹窗生命周期内固定），建唯一索引
--      uk_fingerprint 兜底：网络重试/重复点击不会产生重复记录。
--   2) rating_label 记录评分文案快照（很糟糕/不满意/一般般/满意/超级赞），
--      避免列表展示时二次映射，也避免文案调整影响历史数据。
--   3) dsh_source 区分 WEB 管控台 / CLIENT 客户端；env_info 由提交端采集（UA/
--      分辨率/页面地址），服务端再做长度截断兜底。
--   4) dsh_ip 取 X-Forwarded-For 首段（前端集群经 Nginx 反代），仅作审计追溯。
--   5) 保留字规避：原 status/content/contact/source/ip 命中内网保留字，统一加
--      dsh_ 前缀（dsh_status/dsh_content/dsh_contact/dsh_source/dsh_ip）。
-- =====================================================================

DROP TABLE IF EXISTS tbl_feedback;

CREATE TABLE tbl_feedback (
    id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    rating         TINYINT      NOT NULL                COMMENT '评分 1~5(1很糟糕/2不满意/3一般般/4满意/5超级赞)',
    rating_label   VARCHAR(16)  DEFAULT NULL            COMMENT '评分文案快照',
    dsh_content    VARCHAR(1000) DEFAULT NULL           COMMENT '意见建议(选填, ≤500 字)(规避保留字 content)',
    issue_types    VARCHAR(128) DEFAULT NULL            COMMENT '问题类型(逗号分隔枚举, 低分场景归类)',
    dsh_contact    VARCHAR(64)  DEFAULT NULL            COMMENT '联系方式(选填, 便于回访)(规避保留字 contact)',
    client_version VARCHAR(64)  DEFAULT NULL            COMMENT '提交方版本号',
    dsh_source     VARCHAR(16)  NOT NULL DEFAULT 'WEB'  COMMENT '来源: WEB管控台/CLIENT客户端(规避保留字 source)',
    env_info       VARCHAR(1000) DEFAULT NULL           COMMENT '环境信息(UA/分辨率/页面地址, 由提交端采集)',
    dsh_ip         VARCHAR(64)  DEFAULT NULL            COMMENT '提交端IP(X-Forwarded-For 首段)(规避保留字 ip)',
    dsh_status     VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '处理状态: PENDING待处理/PROCESSING处理中/DONE已处理(规避保留字 status)',
    fingerprint    VARCHAR(64)  DEFAULT NULL            COMMENT '幂等键(前端生成, 30 分钟内去重)',
    user_id        VARCHAR(64)  DEFAULT NULL            COMMENT '用户ID(参考 tbl_client_session_report)',
    user_name      VARCHAR(128) DEFAULT NULL            COMMENT '用户名(参考 tbl_client_session_report)',
    department     VARCHAR(128) DEFAULT NULL            COMMENT '部门(参考 tbl_client_session_report)',
    tenant_id      VARCHAR(64)  DEFAULT NULL            COMMENT '租户ID(参考 tbl_client_session_report)',
    create_by      VARCHAR(64)  DEFAULT NULL            COMMENT '创建人(共享Token下为配置账号)',
    update_by      VARCHAR(64)  DEFAULT NULL            COMMENT '更新人',
    create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_fingerprint (fingerprint),
    KEY idx_create_time (create_time),
    KEY idx_rating_create (rating, create_time),
    KEY idx_user_id (user_id),
    KEY idx_tenant_id (tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='意见反馈表(设置-意见反馈)';
