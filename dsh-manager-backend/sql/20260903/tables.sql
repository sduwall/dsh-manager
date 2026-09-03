-- =====================================================================
-- 增量建表 / 变更脚本（20260903）
-- 版本：20260903（承接 20260902 基线）
-- 数据库：MySQL **5.7.28**（InnoDB / utf8mb4 / utf8mb4_general_ci / time_zone +08:00）
--
-- 本脚本为**增量**脚本，仅在已执行 20260820 / 20260901 / 20260902 基线的库上执行。
-- 内容分两部分：
--   A. 新增表（CREATE TABLE IF NOT EXISTS，幂等，可重复执行）：
--      能力分析 8 张（插件/技能 info + 4 日志 + 2 usage）
--      埋点系统 3 张（config / events / consumer_offset）
--   B. 已有表变更（ALTER ... CHANGE COLUMN，**仅执行一次**，重复执行会报 Unknown column）：
--      会话主表 / 发版表 / 反馈表 命中内网保留字的列统一加 dsh_ 前缀
--
-- 执行方式：
--   # 命令行（生产）
--   mysql -h<host> -P<port> -u<user> -p --default-character-set=utf8mb4 <db> < tables.sql
--   # docker
--   docker exec -i mysql8 mysql --default-character-set=utf8mb4 -uroot -p<pass> <db> < tables.sql
--
-- ⚠️ 执行顺序：先跑 A 段（幂等安全），确认无误后再单独执行 B 段（不可重复）。
--    生产建议 A、B 分段执行；若需全量一键，可整段复制，但 B 段只能跑一次。
--
-- 5.7 兼容性自查（本脚本与 dsh-manager-backend 内所有 SQL/Mapper 已据此核对）：
--   - 不用 CTE (WITH ... AS)（5.7 不支持；按需用 derived-table + UNION ALL 等价改造）
--   - 不用 utf8mb4_0900_ai_ci 等 8.0 默认排序规则（5.7 不识别）
--   - 不用 JSON / GENERATED ALWAYS / CHECK 等 8.0 新特性
--   - PARTITION BY RANGE 仅在 tbl_client_session_report_log 用，5.7 兼容
--   - INSERT ... ON DUPLICATE KEY / INSERT IGNORE / 派生表 GROUP BY 受
--     ONLY_FULL_GROUP_BY 约束，所有非聚合列已并入 GROUP BY
-- =====================================================================

-- =============================================================================
-- A. 新增表
-- =============================================================================

-- ---------------------------------------------------------------------------
-- A-1 能力分析 · 插件原信息（基础信息，全局共享，不按租户隔离）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_info` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT,
  `cap_code`        VARCHAR(64)  NOT NULL COMMENT '能力编码（唯一）',
  `cap_name`        VARCHAR(128) NOT NULL COMMENT '能力名称',
  `cap_version`     VARCHAR(32)  NOT NULL DEFAULT '1.0.0' COMMENT '版本号',
  `cap_description` VARCHAR(500) DEFAULT NULL COMMENT '描述',
  `cap_icon`        VARCHAR(500) DEFAULT NULL COMMENT '图标',
  `cap_enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-禁用',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cap_code` (`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件原信息（基础信息）';

-- ---------------------------------------------------------------------------
-- A-2 能力分析 · 技能原信息（基础信息，全局共享，不按租户隔离）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_info` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT,
  `cap_code`        VARCHAR(64)  NOT NULL COMMENT '能力编码（唯一）',
  `cap_name`        VARCHAR(128) NOT NULL COMMENT '能力名称',
  `cap_version`     VARCHAR(32)  NOT NULL DEFAULT '1.0.0' COMMENT '版本号',
  `cap_description` VARCHAR(500) DEFAULT NULL COMMENT '描述',
  `cap_icon`        VARCHAR(500) DEFAULT NULL COMMENT '图标',
  `cap_enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '1-启用 0-禁用',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cap_code` (`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能原信息（基础信息）';

-- ---------------------------------------------------------------------------
-- A-3 能力分析 · 插件安装事件日志（每次安装/卸载上报一条）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_install_log` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT,
  `message_id`     VARCHAR(64)  DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code`       VARCHAR(64)  NOT NULL COMMENT '能力编码',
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

-- ---------------------------------------------------------------------------
-- A-4 能力分析 · 插件调用事件日志（每次调用上报一条）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_invoke_log` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT,
  `message_id`    VARCHAR(64)  DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code`      VARCHAR(64)  NOT NULL COMMENT '能力编码',
  `cap_version`   VARCHAR(32)  DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant`        VARCHAR(64)  DEFAULT '',
  `user_id`       VARCHAR(64)  DEFAULT NULL,
  `user_name`     VARCHAR(128) DEFAULT NULL,
  `client_id`     VARCHAR(128) NOT NULL,
  `client_ip`     VARCHAR(64)  NOT NULL,
  `invoke_status` TINYINT      NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
  `duration_ms`   INT          DEFAULT NULL COMMENT '耗时（毫秒）',
  `response_code` VARCHAR(16)  DEFAULT NULL COMMENT '响应码',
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

-- ---------------------------------------------------------------------------
-- A-5 能力分析 · 技能安装事件日志（每次安装/卸载上报一条）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_install_log` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT,
  `message_id`     VARCHAR(64)  DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code`       VARCHAR(64)  NOT NULL COMMENT '能力编码',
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

-- ---------------------------------------------------------------------------
-- A-6 能力分析 · 技能调用事件日志（每次调用上报一条）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_invoke_log` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT,
  `message_id`    VARCHAR(64)  DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code`      VARCHAR(64)  NOT NULL COMMENT '能力编码',
  `cap_version`   VARCHAR(32)  DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant`        VARCHAR(64)  DEFAULT '',
  `user_id`       VARCHAR(64)  DEFAULT NULL,
  `user_name`     VARCHAR(128) DEFAULT NULL,
  `client_id`     VARCHAR(128) NOT NULL,
  `client_ip`     VARCHAR(64)  NOT NULL,
  `invoke_status` TINYINT      NOT NULL DEFAULT 1 COMMENT '1-成功 0-失败',
  `duration_ms`   INT          DEFAULT NULL COMMENT '耗时（毫秒）',
  `response_code` VARCHAR(16)  DEFAULT NULL COMMENT '响应码',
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

-- ---------------------------------------------------------------------------
-- A-7 能力分析 · 插件客户端当前在用/调用快照（upload/used 与 upload/called 写入）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_client_usage` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT,
  `cap_code`         VARCHAR(64)  NOT NULL COMMENT '能力编码',
  `cap_version`      VARCHAR(32)  DEFAULT NULL,
  `tenant`           VARCHAR(64)  DEFAULT '',
  `user_id`          VARCHAR(64)  DEFAULT NULL,
  `user_name`        VARCHAR(128) DEFAULT NULL,
  `client_id`        VARCHAR(128) NOT NULL,
  `client_ip`        VARCHAR(64)  NOT NULL,
  `is_used`          TINYINT      NOT NULL DEFAULT 0 COMMENT '当前是否在使用（已装/启用）',
  `is_called`        TINYINT      NOT NULL DEFAULT 0 COMMENT '当前是否在调用',
  `last_active_time` DATETIME     DEFAULT NULL,
  `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_client_cap` (`client_id`, `cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件客户端当前在用/调用快照';

-- ---------------------------------------------------------------------------
-- A-8 能力分析 · 技能客户端当前在用/调用快照（upload/used 与 upload/called 写入）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_client_usage` (
  `id`               BIGINT       NOT NULL AUTO_INCREMENT,
  `cap_code`         VARCHAR(64)  NOT NULL COMMENT '能力编码',
  `cap_version`      VARCHAR(32)  DEFAULT NULL,
  `tenant`           VARCHAR(64)  DEFAULT '',
  `user_id`          VARCHAR(64)  DEFAULT NULL,
  `user_name`        VARCHAR(128) DEFAULT NULL,
  `client_id`        VARCHAR(128) NOT NULL,
  `client_ip`        VARCHAR(64)  NOT NULL,
  `is_used`          TINYINT      NOT NULL DEFAULT 0 COMMENT '当前是否在使用（已装/启用）',
  `is_called`        TINYINT      NOT NULL DEFAULT 0 COMMENT '当前是否在调用',
  `last_active_time` DATETIME     DEFAULT NULL,
  `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_client_cap` (`client_id`, `cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能客户端当前在用/调用快照';

-- ---------------------------------------------------------------------------
-- A-9 埋点系统 · 埋点配置元数据（后台维护，SDK 低频拉取并本地缓存）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_config` (
  `id`               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `app_id`           VARCHAR(64)   NOT NULL COMMENT '应用标识，SDK 按 appId 拉取配置',
  `dsh_event`        VARCHAR(128)  NOT NULL COMMENT '事件名，与上报 event 字段一致（event 为内部保留字，列名加 dsh_ 前缀）',
  `event_desc`       VARCHAR(255)  DEFAULT NULL COMMENT '事件中文说明，仅后台展示',
  `enabled`          TINYINT       NOT NULL DEFAULT 1 COMMENT '事件开关：1-采集 0-关闭（SDK 本地判断，关闭直接丢弃）',
  `sample_rate`      DECIMAL(5,4)  NOT NULL DEFAULT 1.0000 COMMENT '采样率 [0,1]，SDK 本地随机采样，1=全采',
  `allow_dimensions` JSON          DEFAULT NULL COMMENT '允许采集的维度白名单，JSON 数组；NULL=不限制',
  `remark`           VARCHAR(500)  DEFAULT NULL COMMENT '备注',
  `create_time`      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time`      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_app_event` (`app_id`, `dsh_event`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点配置元数据（事件开关/采样率/维度白名单）';

-- ---------------------------------------------------------------------------
-- A-10 埋点系统 · 原始埋点明细（唯一写入口，只追加；消费任务按 id 顺序扫描）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_events` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '自增主键，消费位点依据',
  `message_id`   VARCHAR(64)  NOT NULL COMMENT '客户端 UUID，幂等键',
  `dsh_type`     VARCHAR(32)  NOT NULL DEFAULT 'track' COMMENT 'Segment 类型：track/page/identify/screen（type 为内部保留字）',
  `dsh_event`    VARCHAR(128) NOT NULL COMMENT '事件名（event 为内部保留字）',
  `app_id`       VARCHAR(64)  DEFAULT NULL COMMENT '应用标识',
  `user_id`      VARCHAR(64)  DEFAULT NULL COMMENT '登录用户 id',
  `user_name`    VARCHAR(128) DEFAULT NULL COMMENT '用户名称',
  `tenant_id`    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '租户 id，空串表示全局共享',
  `tenant_name`  VARCHAR(128) DEFAULT NULL COMMENT '租户名称',
  `client_id`    VARCHAR(128) NOT NULL COMMENT '客户端机器标识（必填）',
  `client_ip`    VARCHAR(64)  NOT NULL COMMENT '客户端 IP（必填）',
  `anonymous_id` VARCHAR(64)  DEFAULT NULL COMMENT '匿名标识，未登录时使用',
  `event_time`   DATETIME     NOT NULL COMMENT '事件发生时间（客户端 timestamp）',
  `dsh_context`  JSON         DEFAULT NULL COMMENT '公共上下文：设备/页面/版本等（context 为内部保留字）',
  `properties`   JSON         DEFAULT NULL COMMENT '业务自定义维度，新增维度直接追加字段，接口不变',
  `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '服务端落库时间，清理任务依据',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_event_ct` (`dsh_event`, `create_time`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='原始埋点明细（保留 90 天，禁止看板直接聚合查询）';

-- ---------------------------------------------------------------------------
-- A-11 埋点系统 · 消费位点表（断点续消费；每个业务消费任务一行）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_consumer_offset` (
  `consumer_name` VARCHAR(64)  NOT NULL COMMENT '消费任务名，主键',
  `last_read_id`  BIGINT       NOT NULL DEFAULT 0 COMMENT '已消费到的 tbl_track_events.id',
  `last_run_time` DATETIME     DEFAULT NULL COMMENT '上次消费时间',
  `remark`        VARCHAR(255) DEFAULT NULL COMMENT '备注',
  `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`consumer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点消费位点（断点续消费）';

-- ---------------------------------------------------------------------------
-- A-12 埋点系统 · 初始化：业务消费任务位点 + 默认埋点配置（幂等）
-- ---------------------------------------------------------------------------
INSERT INTO `tbl_track_consumer_offset` (`consumer_name`, `last_read_id`, `remark`)
VALUES ('capability_dashboard', 0, '技能/插件埋点解析入库任务（写回 tbl_plugin_*/tbl_skill_*）'),
       ('feedback_collect', 0, '用户反馈埋点解析入库任务（写回 tbl_feedback）')
ON DUPLICATE KEY UPDATE `remark` = VALUES(`remark`);

INSERT INTO `tbl_track_config` (`app_id`, `dsh_event`, `event_desc`, `enabled`, `sample_rate`, `allow_dimensions`)
VALUES
    ('dsh-client', 'user_feedback', '用户反馈提交', 1, 1.0000,
     JSON_ARRAY('rating', 'content', 'issueTypes', 'contact', 'clientVersion', 'envInfo', 'department')),
    ('dsh-client', 'plugin_market_install', '插件市场插件安装', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'installStatus')),
    ('dsh-client', 'plugin_market_uninstall', '插件市场插件卸载', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'installStatus')),
    ('dsh-client', 'plugin_market_invoke', '插件市场插件调用', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'invokeStatus', 'durationMs', 'responseCode')),
    ('dsh-client', 'skillhub_skill_install', 'skillhub技能安装', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'installStatus')),
    ('dsh-client', 'skillhub_skill_uninstall', 'skillhub技能卸载', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'installStatus')),
    ('dsh-client', 'skillhub_skill_invoke', 'skillhub技能调用', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'invokeStatus', 'durationMs', 'responseCode')),
    ('dsh-client', 'local_plugin_upload', '本地插件上传', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'packageUrl', 'filePath', 'fileSize', 'uploader')),
    ('dsh-client', 'local_skill_upload', '本地技能上传', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'packageUrl', 'filePath', 'fileSize', 'uploader')),
    ('dsh-client', 'plugin_install_detail', '插件安装详情', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'installStatus', 'dependsOn', 'sizeBytes', 'installPath', 'errorMessage', 'durationMs')),
    ('dsh-client', 'skill_install_detail', '技能安装详情', 1, 1.0000,
     JSON_ARRAY('capCode', 'capKind', 'capName', 'capVersion', 'installStatus', 'dependsOn', 'sizeBytes', 'installPath', 'errorMessage', 'durationMs'))
ON DUPLICATE KEY UPDATE `event_desc` = VALUES(`event_desc`), `allow_dimensions` = VALUES(`allow_dimensions`);


-- =============================================================================
-- B. 已有表变更（ALTER，**仅执行一次**，重复执行会报 Unknown column）
--
-- 命中内网保留字清单的列统一加 dsh_ 前缀（与 Entity @TableField / Mapper XML 别名一致）。
-- 执行前请确认应用已发布对应版本（代码已同步 dsh_ 前缀列名）。
-- =============================================================================

-- ---------------------------------------------------------------------------
-- B-1 会话主表 tbl_client_session_report：status -> dsh_status
--     （idx_status_heartbeat 由 MySQL 自动跟随改名，无需重建）
-- ---------------------------------------------------------------------------
ALTER TABLE `tbl_client_session_report`
  CHANGE COLUMN `status` `dsh_status` VARCHAR(16) NOT NULL DEFAULT 'ONLINE' COMMENT '会话状态：ONLINE/CLOSED/TIMEOUT';

-- ---------------------------------------------------------------------------
-- B-2 发版表 tbl_release_note：version/title/content_md/status -> dsh_ 前缀
-- ---------------------------------------------------------------------------
ALTER TABLE `tbl_release_note`
  CHANGE COLUMN `version`    `dsh_version`    VARCHAR(32)  NOT NULL,
  CHANGE COLUMN `title`      `dsh_title`      VARCHAR(128) DEFAULT NULL,
  CHANGE COLUMN `content_md` `dsh_content_md` TEXT,
  CHANGE COLUMN `status`     `dsh_status`     VARCHAR(16)  NOT NULL DEFAULT 'DRAFT';

-- ---------------------------------------------------------------------------
-- B-3 反馈表 tbl_feedback：content/contact/source/ip/status -> dsh_ 前缀 + 补齐业务字段
-- ---------------------------------------------------------------------------
ALTER TABLE `tbl_feedback`
  CHANGE COLUMN `content` `dsh_content` VARCHAR(1000) DEFAULT NULL,
  CHANGE COLUMN `contact` `dsh_contact` VARCHAR(64)   DEFAULT NULL,
  CHANGE COLUMN `source`  `dsh_source`  VARCHAR(16)   NOT NULL DEFAULT 'WEB',
  CHANGE COLUMN `ip`      `dsh_ip`      VARCHAR(64)   DEFAULT NULL,
  CHANGE COLUMN `status`  `dsh_status`  VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
  ADD COLUMN `user_id`    VARCHAR(64)   DEFAULT NULL AFTER `fingerprint`,
  ADD COLUMN `user_name`  VARCHAR(128)  DEFAULT NULL AFTER `user_id`,
  ADD COLUMN `department` VARCHAR(128)  DEFAULT NULL AFTER `user_name`,
  ADD COLUMN `tenant_id`  VARCHAR(64)   DEFAULT NULL AFTER `department`;
