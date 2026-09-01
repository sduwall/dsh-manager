-- =====================================================================
-- 客户端管控台 - 增量建表脚本（20260901）
-- 版本：20260901（承接 20260820 基线）
-- 数据库：MySQL 8.0（InnoDB / utf8mb4）
-- 说明：
--   1) 本脚本为**增量**脚本，仅在已执行 20260820 基线的库上执行，
--      新建 tbl_release_note（版本发布说明）与 tbl_feedback（意见反馈）。
--   2) 使用 CREATE TABLE IF NOT EXISTS，可重复执行；样例数据（V6）按
--      dsh_version 判重，重复执行不产生重复记录。
--   3) 生产环境若不需要样例版本数据，跳过文件末尾的初始化语句即可。
--   4) 集群部署说明：
--      - "最新/NEW" 标记不落库，由查询时计算，避免多实例写标记不一致；
--      - dsh_version 唯一索引 uk_dsh_version 保证并发发布同一版本号的幂等；
--      - fingerprint 唯一索引保证反馈重复提交的幂等。
--   5) 保留字规避：status/version/title/content_md（release_note）与
--      status/content/contact/source/ip（feedback）命中内网保留字，统一加
--      dsh_ 前缀。与 Flyway V4/V5/V6 保持一致。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. 版本发布说明表 tbl_release_note（设置 - 版本情况）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tbl_release_note (
    id            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    dsh_version   VARCHAR(32) NOT NULL                COMMENT '版本号(x.y.z, 如 0.3.10), 全局唯一(规避保留字 version)',
    dsh_title     VARCHAR(128) DEFAULT NULL           COMMENT '版本标题(如 插件生态与稳定性更新)(规避保留字 title)',
    release_date  DATE         DEFAULT NULL           COMMENT '发布日期(展示用)',
    dsh_content_md TEXT                                COMMENT '更新内容 Markdown 原文(分节约定: 新增功能/修复/其他变动)(规避保留字 content)',
    dsh_status    VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT '状态: DRAFT草稿/PUBLISHED已发布/OFFLINE已下线(规避保留字 status)',
    publish_time  DATETIME    DEFAULT NULL            COMMENT '发布时间(下线后保留最近一次发布时间)',
    is_enabled    TINYINT(1)  NOT NULL DEFAULT 1      COMMENT '逻辑删除标记: 1=有效, 0=已删除',
    create_by     VARCHAR(64) DEFAULT NULL            COMMENT '创建人',
    update_by     VARCHAR(64) DEFAULT NULL            COMMENT '更新人',
    create_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    update_time   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_dsh_version (dsh_version),
    KEY idx_dsh_status_publish (dsh_status, publish_time),
    KEY idx_dsh_enabled_status (is_enabled, dsh_status, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本发布说明表(设置-版本情况)';

-- ---------------------------------------------------------------------
-- 2. 意见反馈表 tbl_feedback（设置 - 意见反馈）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tbl_feedback (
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

-- ---------------------------------------------------------------------
-- 3. 可选：版本说明样例数据（v0.3.10，占位，生产无真实内容时可跳过）
-- ---------------------------------------------------------------------
INSERT INTO tbl_release_note
    (dsh_version, dsh_title, release_date, dsh_content_md, dsh_status, publish_time, is_enabled, create_by, update_by, create_time, update_time)
SELECT
    '0.3.10',
    '设置模块与稳定性更新',
    '2026-09-01',
    CONCAT(
        '## 新增功能\n',
        '- 新增【设置】模块，支持提交意见反馈（5 档星级评分 + 建议描述）\n',
        '- 新增【版本情况】模块，按版本展示更新内容，区分新增功能、修复、其他变动\n',
        '- 版本内容支持 Markdown 编写，前端与客户端均渲染为格式化内容\n',
        '\n',
        '## 修复\n',
        '- 修复会话列表在租户筛选下分页跳页后条件丢失的问题\n',
        '- 修复心跳超时兜底偶发把已关闭会话误置为 TIMEOUT 的问题\n',
        '- 修复模型管理编辑生效时间区间后列表未及时刷新的问题\n',
        '\n',
        '## 其他变动\n',
        '- 在线监控默认轮询间隔调整为 30 秒，支持手动暂停\n',
        '- 版本分布统计图例交互优化，支持点击图例隐藏对应版本\n'
    ),
    'PUBLISHED',
    '2026-09-01 18:00:00',
    1,
    'system',
    'system',
    NOW(),
    NOW()
WHERE NOT EXISTS (SELECT 1 FROM (SELECT dsh_version FROM tbl_release_note WHERE dsh_version = '0.3.10') t);
