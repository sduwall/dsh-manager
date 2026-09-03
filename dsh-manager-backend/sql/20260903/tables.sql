-- =============================================================================
-- 客户端管控台 - 完整建表脚本（全量基线）
-- 版本：20260903
-- 数据库：MySQL 8.0（InnoDB / utf8mb4）
--
-- 用途：一次性建齐所有业务表（共 19 张），供首次部署 / 重建环境 / 本地联调直接执行。
--       整合了历史增量脚本的最终权威结构，并覆盖全部「保留字列名加 dsh_ 前缀」变更。
--
-- 幂等性：本脚本全部使用 CREATE TABLE IF NOT EXISTS + INSERT ... ON DUPLICATE KEY /
--         WHERE NOT EXISTS，可重复执行不报错。
--
-- 执行方式（任选其一）：
--   1) 容器内：  docker exec -i mysql8 mysql --default-character-set=utf8mb4 testdb < tables.sql
--   2) 本机客户端：mysql -h127.0.0.1 -P3306 -uroot -p123456 --default-character-set=utf8mb4 testdb < tables.sql
--
-- 表清单（19 张）：
--   A. 会话监控（3）：tbl_client_session_report / tbl_client_session_report_log / tbl_model_info
--   B. 设置-发版轨迹（1）：tbl_release_note
--   C. 设置-意见反馈（1）：tbl_feedback
--   D. 限流配置（3）：tbl_api_rate_limit / tbl_api_rate_limit_setting / tbl_api_rate_limit_counter
--   E. 埋点系统（3）：tbl_track_config / tbl_track_events / tbl_track_consumer_offset
--   F. 插件与技能分析（8）：tbl_plugin_info / tbl_skill_info /
--      tbl_plugin_install_log / tbl_plugin_invoke_log /
--      tbl_skill_install_log / tbl_skill_invoke_log /
--      tbl_plugin_client_usage / tbl_skill_client_usage
--
-- 保留字规避约定（务必遵守）：status / version / title / content / contact / source / ip /
--   name / scope / limit / window / type / event / context 命中内网保留字，统一加 dsh_ 前缀。
--
-- ⚠️ 重建语义：本脚本开头会 DROP 全部 19 张业务表后重建（保证结构与权威版本完全一致）。
--    ⚠️ 会清空这 19 张表的数据！仅用于「首次部署 / 重建环境」。
--    若需保留数据，请勿执行本脚本，改用各日期目录下的增量 ALTER 脚本平滑升级。
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 0. 清理旧表（保证后续 CREATE 重建出权威结构）
-- -----------------------------------------------------------------------------
SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS `tbl_client_session_report`;
DROP TABLE IF EXISTS `tbl_client_session_report_log`;
DROP TABLE IF EXISTS `tbl_model_info`;
DROP TABLE IF EXISTS `tbl_release_note`;
DROP TABLE IF EXISTS `tbl_feedback`;
DROP TABLE IF EXISTS `tbl_api_rate_limit`;
DROP TABLE IF EXISTS `tbl_api_rate_limit_setting`;
DROP TABLE IF EXISTS `tbl_api_rate_limit_counter`;
DROP TABLE IF EXISTS `tbl_track_config`;
DROP TABLE IF EXISTS `tbl_track_events`;
DROP TABLE IF EXISTS `tbl_track_consumer_offset`;
DROP TABLE IF EXISTS `tbl_plugin_info`;
DROP TABLE IF EXISTS `tbl_skill_info`;
DROP TABLE IF EXISTS `tbl_plugin_install_log`;
DROP TABLE IF EXISTS `tbl_plugin_invoke_log`;
DROP TABLE IF EXISTS `tbl_skill_install_log`;
DROP TABLE IF EXISTS `tbl_skill_invoke_log`;
DROP TABLE IF EXISTS `tbl_plugin_client_usage`;
DROP TABLE IF EXISTS `tbl_skill_client_usage`;
-- 兼容旧表名（v7/v8 遗留），一并清理
DROP TABLE IF EXISTS `tbl_capability_item`;
DROP TABLE IF EXISTS `tbl_capability_daily_stat`;
DROP TABLE IF EXISTS `tbl_capability_install_dist`;
DROP TABLE IF EXISTS `capability_info`;
DROP TABLE IF EXISTS `capability_install_log`;
DROP TABLE IF EXISTS `capability_invoked_log`;
DROP TABLE IF EXISTS `capability_client_usage`;
SET FOREIGN_KEY_CHECKS = 1;

-- =============================================================================
-- A1. 会话主表 tbl_client_session_report（汇总 upsert，支撑实时监控/统计）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_client_session_report` (
    `id`                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `client_id`           VARCHAR(64)  NOT NULL                COMMENT '客户端唯一标识(硬件MAC地址)',
    `api_key`             VARCHAR(128) DEFAULT NULL            COMMENT '上报携带的API Key(审计/追溯,不参与鉴权)',
    `user_id`             VARCHAR(64)  DEFAULT NULL            COMMENT '用户ID',
    `user_name`           VARCHAR(128) DEFAULT NULL            COMMENT '用户名',
    `department`          VARCHAR(128) DEFAULT NULL            COMMENT '部门',
    `tenant_id`           VARCHAR(64)  DEFAULT NULL            COMMENT '租户ID',
    `user_ip`             VARCHAR(45)  DEFAULT NULL            COMMENT '用户IP(IPv4/IPv6)',
    `client_version`      VARCHAR(32)  NOT NULL                COMMENT '客户端版本号',
    `login_time`          DATETIME     NOT NULL                COMMENT '客户端登录时间',
    `close_time`          DATETIME     DEFAULT NULL            COMMENT '客户端关闭时间;为空表示在线',
    `online_duration`     BIGINT       NOT NULL DEFAULT 0      COMMENT '在线时长(秒)',
    `exception_info`      TEXT         DEFAULT NULL            COMMENT '异常信息',
    `dsh_status`          VARCHAR(16)  NOT NULL DEFAULT 'ONLINE' COMMENT '会话状态: ONLINE/CLOSED/TIMEOUT',
    `last_heartbeat_time` DATETIME     DEFAULT NULL            COMMENT '最后心跳时间',
    `report_time`         DATETIME     NOT NULL                COMMENT '最后一次上报时间',
    `create_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `update_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_client_login` (`client_id`, `login_time`),
    KEY `idx_status_heartbeat` (`dsh_status`, `last_heartbeat_time`),
    KEY `idx_client_id` (`client_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_tenant_id` (`tenant_id`),
    KEY `idx_user_ip` (`user_ip`),
    KEY `idx_login_time` (`login_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端会话主表(汇总)';

-- =============================================================================
-- A2. 上报明细日志表 tbl_client_session_report_log（追加，按月 RANGE 分区）
--     上线时请将分区按当前月份调整（本脚本以 2026-08/09 为例）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_client_session_report_log` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '日志主键ID',
    `session_id`      BIGINT       DEFAULT NULL            COMMENT '关联会话主表ID(tbl_client_session_report.id)',
    `report_type`     VARCHAR(16)  NOT NULL                COMMENT '上报类型: LOGIN/HEARTBEAT/CLOSE/TIMEOUT',
    `client_id`       VARCHAR(64)  NOT NULL                COMMENT '客户端唯一标识(硬件MAC地址)',
    `api_key`         VARCHAR(128) DEFAULT NULL            COMMENT '上报携带的API Key',
    `user_id`         VARCHAR(64)  DEFAULT NULL            COMMENT '用户ID',
    `user_name`       VARCHAR(128) DEFAULT NULL            COMMENT '用户名',
    `department`      VARCHAR(128) DEFAULT NULL            COMMENT '部门',
    `tenant_id`       VARCHAR(64)  DEFAULT NULL            COMMENT '租户ID',
    `user_ip`         VARCHAR(45)  DEFAULT NULL            COMMENT '用户IP(本次上报携带)',
    `client_version`  VARCHAR(32)  DEFAULT NULL            COMMENT '客户端版本号',
    `login_time`      DATETIME     DEFAULT NULL            COMMENT '客户端登录时间',
    `close_time`      DATETIME     DEFAULT NULL            COMMENT '客户端关闭时间(仅CLOSE)',
    `online_duration` BIGINT       DEFAULT NULL            COMMENT '在线时长(秒)',
    `exception_info`  TEXT         DEFAULT NULL            COMMENT '异常信息(仅CLOSE可能携带)',
    `report_time`     DATETIME     DEFAULT NULL            COMMENT '客户端上报时间',
    `server_time`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '服务端接收时间',
    `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间(分区键)',
    PRIMARY KEY (`id`, `create_time`),
    KEY `idx_client_login` (`client_id`, `login_time`),
    KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端上报明细日志'
PARTITION BY RANGE (TO_DAYS(`create_time`)) (
    PARTITION p_202608 VALUES LESS THAN (TO_DAYS('2026-09-01')),
    PARTITION p_202609 VALUES LESS THAN (TO_DAYS('2026-10-01')),
    PARTITION p_202610 VALUES LESS THAN (TO_DAYS('2026-11-01')),
    PARTITION p_max    VALUES LESS THAN MAXVALUE
);

-- =============================================================================
-- A3. 模型信息表 tbl_model_info（显示模型 ↔ 真实模型映射 + 生效时间区间）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_model_info` (
    `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `display_model_id`  VARCHAR(128) NOT NULL                COMMENT '显示模型ID(对外暴露给客户端)',
    `real_model_id`     VARCHAR(128) NOT NULL                COMMENT '真实模型ID(实际路由到的模型)',
    `model_type`        VARCHAR(32)  DEFAULT NULL            COMMENT '模型类型(如 文本/多模态)',
    `effective_periods` VARCHAR(255) DEFAULT NULL            COMMENT '生效时间区间(每天小时,左闭右开,逗号分隔如 1-4,10-15;空=全天)',
    `remark`            VARCHAR(512) DEFAULT NULL            COMMENT '备注',
    `is_enabled`        TINYINT(1)   NOT NULL DEFAULT 1      COMMENT '逻辑删除标记: 1=有效, 0=已删除',
    `create_by`         VARCHAR(64)  DEFAULT NULL            COMMENT '创建人',
    `update_by`         VARCHAR(64)  DEFAULT NULL            COMMENT '更新人',
    `create_time`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `update_time`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_display_model_id` (`display_model_id`),
    KEY `idx_real_model_id` (`real_model_id`),
    KEY `idx_enabled_create` (`is_enabled`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模型信息表(显示模型与真实模型映射)';

-- =============================================================================
-- B. 版本发布说明表 tbl_release_note（设置 - 版本情况）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_release_note` (
    `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `dsh_version`    VARCHAR(32) NOT NULL                COMMENT '版本号(x.y.z), 全局唯一(规避保留字 version)',
    `dsh_title`      VARCHAR(128) DEFAULT NULL           COMMENT '版本标题(规避保留字 title)',
    `release_date`   DATE         DEFAULT NULL           COMMENT '发布日期(展示用)',
    `dsh_content_md` TEXT                                 COMMENT '更新内容 Markdown 原文(分节: 新增功能/修复/其他变动)',
    `dsh_status`     VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT '状态: DRAFT草稿/PUBLISHED已发布/OFFLINE已下线',
    `publish_time`   DATETIME    DEFAULT NULL            COMMENT '发布时间(下线后保留最近一次)',
    `is_enabled`     TINYINT(1)  NOT NULL DEFAULT 1      COMMENT '逻辑删除标记: 1=有效, 0=已删除',
    `create_by`      VARCHAR(64) DEFAULT NULL            COMMENT '创建人',
    `update_by`      VARCHAR(64) DEFAULT NULL            COMMENT '更新人',
    `create_time`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `update_time`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dsh_version` (`dsh_version`),
    KEY `idx_dsh_status_publish` (`dsh_status`, `publish_time`),
    KEY `idx_dsh_enabled_status` (`is_enabled`, `dsh_status`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本发布说明表(设置-版本情况)';

-- =============================================================================
-- C. 意见反馈表 tbl_feedback（设置 - 意见反馈）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_feedback` (
    `id`             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `rating`         TINYINT       NOT NULL                COMMENT '评分 1~5(1很糟糕/2不满意/3一般般/4满意/5超级赞)',
    `rating_label`   VARCHAR(16)   DEFAULT NULL            COMMENT '评分文案快照',
    `dsh_content`    VARCHAR(1000) DEFAULT NULL            COMMENT '意见建议(选填, ≤500 字)',
    `issue_types`    VARCHAR(128)  DEFAULT NULL            COMMENT '问题类型(逗号分隔枚举)',
    `dsh_contact`    VARCHAR(64)   DEFAULT NULL            COMMENT '联系方式(选填)',
    `client_version` VARCHAR(64)   DEFAULT NULL            COMMENT '提交方版本号',
    `dsh_source`     VARCHAR(16)   NOT NULL DEFAULT 'WEB'  COMMENT '来源: WEB管控台/CLIENT客户端',
    `env_info`       VARCHAR(1000) DEFAULT NULL            COMMENT '环境信息(UA/分辨率/页面地址)',
    `dsh_ip`         VARCHAR(64)   DEFAULT NULL            COMMENT '提交端IP(X-Forwarded-For 首段)',
    `dsh_status`     VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT '处理状态: PENDING/PROCESSING/DONE',
    `fingerprint`    VARCHAR(64)   DEFAULT NULL            COMMENT '幂等键(前端生成, 去重)',
    `user_id`        VARCHAR(64)   DEFAULT NULL            COMMENT '用户ID',
    `user_name`      VARCHAR(128)  DEFAULT NULL            COMMENT '用户名',
    `department`     VARCHAR(128)  DEFAULT NULL            COMMENT '部门',
    `tenant_id`      VARCHAR(64)   DEFAULT NULL            COMMENT '租户ID',
    `create_by`      VARCHAR(64)   DEFAULT NULL            COMMENT '创建人',
    `update_by`      VARCHAR(64)   DEFAULT NULL            COMMENT '更新人',
    `create_time`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `update_time`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_fingerprint` (`fingerprint`),
    KEY `idx_create_time` (`create_time`),
    KEY `idx_rating_create` (`rating`, `create_time`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_tenant_id` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='意见反馈表(设置-意见反馈)';

-- =============================================================================
-- D1. 全局 API 限流规则表 tbl_api_rate_limit（设置 - 限流配置）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_api_rate_limit` (
    `id`                 BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `dsh_name`           VARCHAR(64)  NOT NULL                COMMENT '规则名称(如 反馈提交限流)',
    `dsh_path_pattern`   VARCHAR(128) NOT NULL                COMMENT 'Ant 风格路径匹配',
    `dsh_scope`          VARCHAR(16)  NOT NULL DEFAULT 'IP'   COMMENT '限流维度: IP/TOKEN/CLIENT/GLOBAL/API',
    `dsh_limit_count`    INT          NOT NULL                COMMENT '窗口内允许的最大请求数',
    `dsh_window_seconds` INT          NOT NULL                COMMENT '限流窗口(秒)',
    `dsh_enabled`        TINYINT(1)   NOT NULL DEFAULT 1      COMMENT '是否启用: 1=启用, 0=停用',
    `create_by`          VARCHAR(64)  DEFAULT NULL            COMMENT '创建人',
    `update_by`          VARCHAR(64)  DEFAULT NULL            COMMENT '更新人',
    `create_time`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `update_time`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dsh_path_pattern` (`dsh_path_pattern`),
    KEY `idx_dsh_enabled` (`dsh_enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局 API 限流规则表';

-- =============================================================================
-- D2. 限流兜底设置表 tbl_api_rate_limit_setting（单行 id=1）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_api_rate_limit_setting` (
    `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '单行配置固定主键',
    `dsh_fallback`   VARCHAR(16) NOT NULL DEFAULT 'DB'   COMMENT '兜底计数器类型: DB / LOCAL',
    `dsh_node_count` INT         NOT NULL DEFAULT 1      COMMENT '本地兜底(LOCAL)时的集群机器个数',
    `create_time`    DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
    `update_time`    DATETIME    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局限流兜底设置(单行)';

INSERT INTO `tbl_api_rate_limit_setting` (`id`, `dsh_fallback`, `dsh_node_count`)
VALUES (1, 'DB', 1)
ON DUPLICATE KEY UPDATE `dsh_fallback` = `dsh_fallback`;

-- =============================================================================
-- D3. 限流计数表 tbl_api_rate_limit_counter（redis.enabled=false 时使用）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_api_rate_limit_counter` (
    `scope_key`      VARCHAR(512) NOT NULL COMMENT '限流计数键(规则ID+维度值+API路径)',
    `bucket_start`   BIGINT       NOT NULL COMMENT '固定窗口起始(epoch秒, 已按窗口对齐)',
    `window_seconds` INT          NOT NULL COMMENT '窗口秒数(用于清理判定)',
    `cnt`            INT          NOT NULL DEFAULT 0 COMMENT '窗口内计数',
    PRIMARY KEY (`scope_key`, `bucket_start`),
    KEY `idx_bucket_start` (`bucket_start`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='API 限流计数表(DB 降级实现)';

-- =============================================================================
-- E1. 埋点配置元数据 tbl_track_config（浏览器后台维护，SDK 低频拉取）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_track_config` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `app_id`           VARCHAR(64)  NOT NULL COMMENT '应用标识，SDK 按 appId 拉取配置',
    `dsh_event`        VARCHAR(128) NOT NULL COMMENT '事件名(规避保留字 event)',
    `event_desc`       VARCHAR(255) DEFAULT NULL COMMENT '事件中文说明，仅后台展示',
    `enabled`          TINYINT      NOT NULL DEFAULT 1 COMMENT '事件开关：1-采集 0-关闭',
    `sample_rate`      DECIMAL(5,4) NOT NULL DEFAULT 1.0000 COMMENT '采样率 [0,1]，1=全采',
    `allow_dimensions` JSON         DEFAULT NULL COMMENT '允许采集的维度白名单，JSON 数组；NULL=不限制',
    `remark`           VARCHAR(500) DEFAULT NULL COMMENT '备注',
    `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_app_event` (`app_id`, `dsh_event`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点配置元数据(事件开关/采样率/维度白名单)';

-- =============================================================================
-- E2. 原始埋点明细 tbl_track_events（唯一写入口，只追加不更新）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_track_events` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '自增主键，消费位点依据',
    `message_id`   VARCHAR(64)  NOT NULL COMMENT '客户端 UUID，幂等键',
    `dsh_type`     VARCHAR(32)  NOT NULL DEFAULT 'track' COMMENT 'Segment 类型: track/page/identify/screen',
    `dsh_event`    VARCHAR(128) NOT NULL COMMENT '事件名(规避保留字 event)',
    `app_id`       VARCHAR(64)  DEFAULT NULL COMMENT '应用标识',
    `user_id`      VARCHAR(64)  DEFAULT NULL COMMENT '登录用户 id',
    `user_name`    VARCHAR(128) DEFAULT NULL COMMENT '用户名称',
    `tenant_id`    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '租户 id, '''' 表示全局共享',
    `tenant_name`  VARCHAR(128) DEFAULT NULL COMMENT '租户名称',
    `client_id`    VARCHAR(128) NOT NULL COMMENT '客户端机器标识（必填）',
    `client_ip`    VARCHAR(64)  NOT NULL COMMENT '客户端 IP（必填）',
    `anonymous_id` VARCHAR(64)  DEFAULT NULL COMMENT '匿名标识，未登录时使用',
    `event_time`   DATETIME     NOT NULL COMMENT '事件发生时间（客户端 timestamp）',
    `dsh_context`  JSON         DEFAULT NULL COMMENT '公共上下文(规避保留字 context)',
    `properties`   JSON         DEFAULT NULL COMMENT '业务自定义维度',
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '服务端落库时间，清理任务依据',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_msg_id` (`message_id`),
    KEY `idx_event_ct` (`dsh_event`, `create_time`),
    KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='原始埋点明细(保留 90 天)';

-- =============================================================================
-- E3. 消费位点表 tbl_track_consumer_offset（断点续消费）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_track_consumer_offset` (
    `consumer_name` VARCHAR(64) NOT NULL COMMENT '消费任务名，主键',
    `last_read_id`  BIGINT      NOT NULL DEFAULT 0 COMMENT '已消费到的 tbl_track_events.id',
    `last_run_time` DATETIME    DEFAULT NULL COMMENT '上次消费时间',
    `remark`        VARCHAR(255) DEFAULT NULL COMMENT '备注',
    `update_time`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`consumer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点消费位点(断点续消费)';

-- 初始化：业务消费任务位点
INSERT INTO `tbl_track_consumer_offset` (`consumer_name`, `last_read_id`, `remark`)
VALUES ('capability_dashboard', 0, '技能/插件埋点解析入库任务（写回 tbl_plugin_*/tbl_skill_*）'),
       ('feedback_collect', 0, '用户反馈埋点解析入库任务（写回 tbl_feedback）')
ON DUPLICATE KEY UPDATE `remark` = VALUES(`remark`);

-- 初始化：默认埋点配置
INSERT INTO `tbl_track_config` (`app_id`, `dsh_event`, `event_desc`, `enabled`, `sample_rate`, `allow_dimensions`)
VALUES
    ('dsh-client', 'capability_install', '技能/插件安装卸载', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capKind', 'capVersion', 'installAction', 'installStatus')),
    ('dsh-client', 'capability_invoke', '技能/插件调用', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capKind', 'capVersion', 'invokeStatus', 'durationMs', 'responseCode')),
    ('dsh-client', 'feedback_submit', '用户反馈提交', 1, 1.0000,
     JSON_ARRAY('rating', 'content', 'issueTypes', 'contact', 'clientVersion', 'envInfo', 'department'))
ON DUPLICATE KEY UPDATE `event_desc` = VALUES(`event_desc`);

-- =============================================================================
-- F1. 插件原信息 tbl_plugin_info（基础信息，全局共享）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_plugin_info` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT,
    `cap_code`        VARCHAR(64)  NOT NULL,
    `cap_name`        VARCHAR(128) NOT NULL,
    `cap_version`     VARCHAR(32)  NOT NULL DEFAULT '1.0.0',
    `cap_description` VARCHAR(500) DEFAULT NULL,
    `cap_icon`        VARCHAR(500) DEFAULT NULL,
    `cap_enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-禁用',
    `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_cap_code` (`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件原信息（基础信息）';

-- =============================================================================
-- F2. 技能原信息 tbl_skill_info（基础信息，全局共享）
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_skill_info` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT,
    `cap_code`        VARCHAR(64)  NOT NULL,
    `cap_name`        VARCHAR(128) NOT NULL,
    `cap_version`     VARCHAR(32)  NOT NULL DEFAULT '1.0.0',
    `cap_description` VARCHAR(500) DEFAULT NULL,
    `cap_icon`        VARCHAR(500) DEFAULT NULL,
    `cap_enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-禁用',
    `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_cap_code` (`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能原信息（基础信息）';

-- =============================================================================
-- F3. 插件安装事件日志 tbl_plugin_install_log
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_plugin_install_log` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT,
    `message_id`     VARCHAR(64)  DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
    `cap_code`       VARCHAR(64)  NOT NULL,
    `cap_version`    VARCHAR(32)  DEFAULT NULL COMMENT '上报时的版本快照',
    `tenant`         VARCHAR(64)  DEFAULT '',
    `user_id`        VARCHAR(64)  DEFAULT NULL,
    `user_name`      VARCHAR(128) DEFAULT NULL,
    `client_id`      VARCHAR(128) NOT NULL,
    `client_ip`      VARCHAR(64)  NOT NULL,
    `ins_op`         TINYINT      NOT NULL DEFAULT 1 COMMENT '1-安装 0-卸载',
    `install_status` TINYINT      NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
    `install_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `uninstall_time` DATETIME     DEFAULT NULL,
    `create_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_msg_id` (`message_id`),
    KEY `idx_cap_code` (`cap_code`),
    KEY `idx_tenant` (`tenant`),
    KEY `idx_client_id` (`client_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_install_time` (`install_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件安装事件日志';

-- =============================================================================
-- F4. 插件调用事件日志 tbl_plugin_invoke_log
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_plugin_invoke_log` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT,
    `message_id`    VARCHAR(64)  DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
    `cap_code`      VARCHAR(64)  NOT NULL,
    `cap_version`   VARCHAR(32)  DEFAULT NULL COMMENT '上报时的版本快照',
    `tenant`        VARCHAR(64)  DEFAULT '',
    `user_id`       VARCHAR(64)  DEFAULT NULL,
    `user_name`     VARCHAR(128) DEFAULT NULL,
    `client_id`     VARCHAR(128) NOT NULL,
    `client_ip`     VARCHAR(64)  NOT NULL,
    `invoke_status` TINYINT      NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
    `duration_ms`   INT          DEFAULT NULL,
    `response_code` VARCHAR(16)  DEFAULT NULL,
    `invoke_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_msg_id` (`message_id`),
    KEY `idx_cap_code` (`cap_code`),
    KEY `idx_tenant` (`tenant`),
    KEY `idx_client_id` (`client_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_invoke_time` (`invoke_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件调用事件日志';

-- =============================================================================
-- F5. 技能安装事件日志 tbl_skill_install_log
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_skill_install_log` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT,
    `message_id`     VARCHAR(64)  DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
    `cap_code`       VARCHAR(64)  NOT NULL,
    `cap_version`    VARCHAR(32)  DEFAULT NULL COMMENT '上报时的版本快照',
    `tenant`         VARCHAR(64)  DEFAULT '',
    `user_id`        VARCHAR(64)  DEFAULT NULL,
    `user_name`      VARCHAR(128) DEFAULT NULL,
    `client_id`      VARCHAR(128) NOT NULL,
    `client_ip`      VARCHAR(64)  NOT NULL,
    `ins_op`         TINYINT      NOT NULL DEFAULT 1 COMMENT '1-安装 0-卸载',
    `install_status` TINYINT      NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
    `install_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `uninstall_time` DATETIME     DEFAULT NULL,
    `create_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_msg_id` (`message_id`),
    KEY `idx_cap_code` (`cap_code`),
    KEY `idx_tenant` (`tenant`),
    KEY `idx_client_id` (`client_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_install_time` (`install_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能安装事件日志';

-- =============================================================================
-- F6. 技能调用事件日志 tbl_skill_invoke_log
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_skill_invoke_log` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT,
    `message_id`    VARCHAR(64)  DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
    `cap_code`      VARCHAR(64)  NOT NULL,
    `cap_version`   VARCHAR(32)  DEFAULT NULL COMMENT '上报时的版本快照',
    `tenant`        VARCHAR(64)  DEFAULT '',
    `user_id`       VARCHAR(64)  DEFAULT NULL,
    `user_name`     VARCHAR(128) DEFAULT NULL,
    `client_id`     VARCHAR(128) NOT NULL,
    `client_ip`     VARCHAR(64)  NOT NULL,
    `invoke_status` TINYINT      NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
    `duration_ms`   INT          DEFAULT NULL,
    `response_code` VARCHAR(16)  DEFAULT NULL,
    `invoke_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_msg_id` (`message_id`),
    KEY `idx_cap_code` (`cap_code`),
    KEY `idx_tenant` (`tenant`),
    KEY `idx_client_id` (`client_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_invoke_time` (`invoke_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能调用事件日志';

-- =============================================================================
-- F7. 插件客户端当前在用/调用快照 tbl_plugin_client_usage
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_plugin_client_usage` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT,
    `cap_code`         VARCHAR(64)  NOT NULL,
    `cap_version`      VARCHAR(32)  DEFAULT NULL,
    `tenant`           VARCHAR(64)  DEFAULT '',
    `user_id`          VARCHAR(64)  DEFAULT NULL,
    `user_name`        VARCHAR(128) DEFAULT NULL,
    `client_id`        VARCHAR(128) NOT NULL,
    `client_ip`        VARCHAR(64)  NOT NULL,
    `is_used`          TINYINT      NOT NULL DEFAULT 0 COMMENT '当前是否在使用(已装/启用)',
    `is_called`        TINYINT      NOT NULL DEFAULT 0 COMMENT '当前是否在调用',
    `last_active_time` DATETIME     DEFAULT NULL,
    `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_client_cap` (`client_id`, `cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件客户端当前在用/调用快照';

-- =============================================================================
-- F8. 技能客户端当前在用/调用快照 tbl_skill_client_usage
-- =============================================================================
CREATE TABLE IF NOT EXISTS `tbl_skill_client_usage` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT,
    `cap_code`         VARCHAR(64)  NOT NULL,
    `cap_version`      VARCHAR(32)  DEFAULT NULL,
    `tenant`           VARCHAR(64)  DEFAULT '',
    `user_id`          VARCHAR(64)  DEFAULT NULL,
    `user_name`        VARCHAR(128) DEFAULT NULL,
    `client_id`        VARCHAR(128) NOT NULL,
    `client_ip`        VARCHAR(64)  NOT NULL,
    `is_used`          TINYINT      NOT NULL DEFAULT 0 COMMENT '当前是否在使用(已装/启用)',
    `is_called`        TINYINT      NOT NULL DEFAULT 0 COMMENT '当前是否在调用',
    `last_active_time` DATETIME     DEFAULT NULL,
    `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_client_cap` (`client_id`, `cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能客户端当前在用/调用快照';

-- =============================================================================
-- 可选：版本说明样例数据（v0.3.10，生产无真实内容时可跳过）
-- =============================================================================
INSERT INTO `tbl_release_note`
    (`dsh_version`, `dsh_title`, `release_date`, `dsh_content_md`, `dsh_status`, `publish_time`, `is_enabled`, `create_by`, `update_by`, `create_time`, `update_time`)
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
WHERE NOT EXISTS (SELECT 1 FROM (SELECT `dsh_version` FROM `tbl_release_note` WHERE `dsh_version` = '0.3.10') t);
