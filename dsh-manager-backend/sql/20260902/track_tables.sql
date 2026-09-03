-- =============================================================================
-- 埋点系统建表脚本（Segment 协议 · 纯 MySQL 实现）
--
-- 用途：客户端/浏览器 SDK 统一埋点上报链路（消费后写回各业务原有表，不新建展示表）
-- 库版本：MySQL 8.0 / InnoDB / utf8mb4
-- 幂等：全脚本使用 CREATE TABLE IF NOT EXISTS + INSERT ... ON DUPLICATE KEY，可重复执行
-- 执行：mysql -h<host> -P<port> -u<user> -p <db> < track_tables.sql
--
-- 架构约束（务必遵守）：
--   1. SDK 先拉 /v1/track/config，本地判断 enabled + 采样，不满足直接丢弃，不上报；
--   2. 满足则 POST /v1/track（batch <= 20 条），接口直写 tbl_track_events，返回 202；
--   3. 各业务独立消费任务按 id 增量消费 tbl_track_events（每次 limit 20），解析 properties 后
--      写回该业务原有表（技能/插件写 tbl_skill_*/tbl_plugin_* 日志表），位点存 tbl_track_consumer_offset；
--      不为埋点单独新建展示表，复用业务已有表结构与看板查询；
--   4. 看板只读业务原有表，禁止直接对 tbl_track_events 做 JSON 聚合、禁止全表扫描；
--   5. tbl_track_events 仅保留 90 天，由定时任务按 create_time 分批删除。
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 埋点配置元数据（浏览器后台维护，SDK 低频拉取并本地缓存）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_config` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `app_id`           VARCHAR(64)  NOT NULL COMMENT '应用标识，SDK 按 appId 拉取配置',
    `dsh_event`        VARCHAR(128) NOT NULL COMMENT '事件名，与上报 event 字段一致（event 为内部保留字，列名加 dsh_ 前缀）',
    `event_desc`       VARCHAR(255) DEFAULT NULL COMMENT '事件中文说明，仅后台展示',
    `enabled`          TINYINT      NOT NULL DEFAULT 1 COMMENT '事件开关：1-采集 0-关闭（SDK 本地判断，关闭直接丢弃）',
    `sample_rate`      DECIMAL(5,4) NOT NULL DEFAULT 1.0000 COMMENT '采样率 [0,1]，SDK 本地随机采样，1=全采',
    `allow_dimensions` JSON         DEFAULT NULL COMMENT '允许采集的维度白名单，JSON 数组；NULL=不限制',
    `remark`           VARCHAR(500) DEFAULT NULL COMMENT '备注',
    `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_app_event` (`app_id`, `dsh_event`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '埋点配置元数据（事件开关/采样率/维度白名单）';

-- -----------------------------------------------------------------------------
-- 2. 原始埋点明细（唯一写入口，只追加不更新；消费任务按 id 顺序扫描）
--    message_id 由客户端生成 UUID，唯一索引保证重复上报幂等（INSERT IGNORE）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_events` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '自增主键，消费位点依据',
    `message_id`   VARCHAR(64)  NOT NULL COMMENT '客户端 UUID，幂等键',
    `dsh_type`     VARCHAR(32)  NOT NULL DEFAULT 'track' COMMENT 'Segment 类型：track/page/identify/screen（type 为内部保留字）',
    `dsh_event`    VARCHAR(128) NOT NULL COMMENT '事件名（event 为内部保留字）',
    `app_id`       VARCHAR(64)  DEFAULT NULL COMMENT '应用标识',
    `user_id`      VARCHAR(64)  DEFAULT NULL COMMENT '登录用户 id',
    `user_name`    VARCHAR(128) DEFAULT NULL COMMENT '用户名称',
    `tenant_id`    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '租户 id，'''' 表示全局共享',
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
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '原始埋点明细（保留 90 天，禁止看板直接聚合查询）';

-- -----------------------------------------------------------------------------
-- 3. 消费位点表（断点续消费；每个业务消费任务一行）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_consumer_offset` (
    `consumer_name` VARCHAR(64) NOT NULL COMMENT '消费任务名，主键',
    `last_read_id`  BIGINT      NOT NULL DEFAULT 0 COMMENT '已消费到的 tbl_track_events.id',
    `last_run_time` DATETIME    DEFAULT NULL COMMENT '上次消费时间',
    `remark`        VARCHAR(255) DEFAULT NULL COMMENT '备注',
    `update_time`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`consumer_name`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '埋点消费位点（断点续消费）';

-- -----------------------------------------------------------------------------
-- 4. 初始化：业务消费任务位点 + 默认埋点配置
-- -----------------------------------------------------------------------------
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
