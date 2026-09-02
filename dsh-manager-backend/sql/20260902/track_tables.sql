-- =============================================================================
-- 埋点系统建表脚本（Segment 协议 · 纯 MySQL 实现）
--
-- 用途：客户端/浏览器 SDK 统一埋点上报链路 + 各业务独立预聚合展示表
-- 库版本：MySQL 8.0 / InnoDB / utf8mb4
-- 幂等：全脚本使用 CREATE TABLE IF NOT EXISTS + INSERT ... ON DUPLICATE KEY，可重复执行
-- 执行：mysql -h<host> -P<port> -u<user> -p <db> < track_tables.sql
--
-- 架构约束（务必遵守）：
--   1. SDK 先拉 /v1/track/config，本地判断 enabled + 采样，不满足直接丢弃，不上报；
--   2. 满足则 POST /v1/track（batch <= 20 条），接口直写 tbl_track_events，返回 202；
--   3. 各业务独立消费任务按 id 增量消费 tbl_track_events（每次 limit 20），
--      聚合后 upsert 到各自 tbl_xxx_dashboard 业务展示表，位点存 tbl_track_consumer_offset；
--   4. 看板只读业务展示表，禁止直接对 tbl_track_events 做 JSON 聚合、禁止全表扫描；
--   5. tbl_track_events 仅保留 90 天，由定时任务按 create_time 分批删除。
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 埋点配置元数据（浏览器后台维护，SDK 低频拉取并本地缓存）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_config` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `app_id`           VARCHAR(64)  NOT NULL COMMENT '应用标识，SDK 按 appId 拉取配置',
    `event`            VARCHAR(128) NOT NULL COMMENT '事件名，与上报 event 字段一致',
    `event_desc`       VARCHAR(255) DEFAULT NULL COMMENT '事件中文说明，仅后台展示',
    `enabled`          TINYINT      NOT NULL DEFAULT 1 COMMENT '事件开关：1-采集 0-关闭（SDK 本地判断，关闭直接丢弃）',
    `sample_rate`      DECIMAL(5,4) NOT NULL DEFAULT 1.0000 COMMENT '采样率 [0,1]，SDK 本地随机采样，1=全采',
    `allow_dimensions` JSON         DEFAULT NULL COMMENT '允许采集的维度白名单，JSON 数组；NULL=不限制',
    `remark`           VARCHAR(500) DEFAULT NULL COMMENT '备注',
    `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_app_event` (`app_id`, `event`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '埋点配置元数据（事件开关/采样率/维度白名单）';

-- -----------------------------------------------------------------------------
-- 2. 原始埋点明细（唯一写入口，只追加不更新；消费任务按 id 顺序扫描）
--    message_id 由客户端生成 UUID，唯一索引保证重复上报幂等（INSERT IGNORE）
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_events` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '自增主键，消费位点依据',
    `message_id`   VARCHAR(64)  NOT NULL COMMENT '客户端 UUID，幂等键',
    `type`         VARCHAR(32)  NOT NULL DEFAULT 'track' COMMENT 'Segment 类型：track/page/identify/screen',
    `event`        VARCHAR(128) NOT NULL COMMENT '事件名',
    `app_id`       VARCHAR(64)  DEFAULT NULL COMMENT '应用标识',
    `user_id`      VARCHAR(64)  DEFAULT NULL COMMENT '登录用户 id',
    `user_name`    VARCHAR(128) DEFAULT NULL COMMENT '用户名称',
    `tenant_id`    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '租户 id，'''' 表示全局共享',
    `tenant_name`  VARCHAR(128) DEFAULT NULL COMMENT '租户名称',
    `client_id`    VARCHAR(128) NOT NULL COMMENT '客户端机器标识（必填）',
    `client_ip`    VARCHAR(64)  NOT NULL COMMENT '客户端 IP（必填）',
    `anonymous_id` VARCHAR(64)  DEFAULT NULL COMMENT '匿名标识，未登录时使用',
    `event_time`   DATETIME     NOT NULL COMMENT '事件发生时间（客户端 timestamp）',
    `context`      JSON         DEFAULT NULL COMMENT '公共上下文：设备/页面/版本等',
    `properties`   JSON         DEFAULT NULL COMMENT '业务自定义维度，新增维度直接追加字段，接口不变',
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '服务端落库时间，清理任务依据',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_msg_id` (`message_id`),
    KEY `idx_event_ct` (`event`, `create_time`),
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
-- 4. 业务展示表：技能/插件 按天预聚合（看板直接读，无 JSON 解析）
--    维度：统计日 + 能力类型 + 能力编码 + 租户
--    唯一索引 uk_dim 供消费任务 upsert 累加
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_cap_dashboard` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `stat_date`        DATE         NOT NULL COMMENT '统计日期（按事件发生时间归日）',
    `cap_kind`         VARCHAR(16)  NOT NULL COMMENT '能力类型：PLUGIN / SKILL',
    `cap_code`         VARCHAR(64)  NOT NULL COMMENT '能力编码',
    `cap_name`         VARCHAR(128) DEFAULT NULL COMMENT '能力名称（最近一次上报快照）',
    `tenant_id`        VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '租户 id，'''' 表示全局共享',
    `tenant_name`      VARCHAR(128) DEFAULT NULL COMMENT '租户名称',
    `install_count`    BIGINT       NOT NULL DEFAULT 0 COMMENT '安装次数',
    `install_success`  BIGINT       NOT NULL DEFAULT 0 COMMENT '安装成功次数',
    `uninstall_count`  BIGINT       NOT NULL DEFAULT 0 COMMENT '卸载次数',
    `invoke_count`     BIGINT       NOT NULL DEFAULT 0 COMMENT '调用次数',
    `invoke_success`   BIGINT       NOT NULL DEFAULT 0 COMMENT '调用成功次数',
    `duration_sum_ms`  BIGINT       NOT NULL DEFAULT 0 COMMENT '调用耗时累计(ms)，用于算平均耗时',
    `create_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dim` (`stat_date`, `cap_kind`, `cap_code`, `tenant_id`),
    KEY `idx_kind_date` (`cap_kind`, `stat_date`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '业务展示表：技能/插件按天预聚合';

-- -----------------------------------------------------------------------------
-- 5. 业务展示表：技能/插件 按天去重用户明细
--    去重用户数无法靠 SUM 累加，故用「日 + 能力 + 租户 + 用户」明细行落地，
--    看板侧 COUNT(*) 即为当日去重用户数；行数 = 日活能力×日活用户，量级可控。
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_cap_user_dashboard` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `stat_date`    DATE         NOT NULL COMMENT '统计日期',
    `cap_kind`     VARCHAR(16)  NOT NULL COMMENT '能力类型：PLUGIN / SKILL',
    `cap_code`     VARCHAR(64)  NOT NULL COMMENT '能力编码',
    `tenant_id`    VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '租户 id',
    `user_key`     VARCHAR(128) NOT NULL COMMENT '用户唯一键：user_id 非空取 user_id，否则取 client_id',
    `invoke_count` BIGINT       NOT NULL DEFAULT 0 COMMENT '该用户当日调用次数',
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dim_user` (`stat_date`, `cap_kind`, `cap_code`, `tenant_id`, `user_key`),
    KEY `idx_kind_date_user` (`cap_kind`, `stat_date`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '业务展示表：技能/插件按天去重用户';

-- -----------------------------------------------------------------------------
-- 6. 初始化：技能/插件消费任务位点 + 默认埋点配置
-- -----------------------------------------------------------------------------
INSERT INTO `tbl_track_consumer_offset` (`consumer_name`, `last_read_id`, `remark`)
VALUES ('capability_dashboard', 0, '技能/插件看板聚合消费任务')
ON DUPLICATE KEY UPDATE `remark` = VALUES(`remark`);

INSERT INTO `tbl_track_config` (`app_id`, `event`, `event_desc`, `enabled`, `sample_rate`, `allow_dimensions`)
VALUES
    ('dsh-client', 'capability_install', '技能/插件安装卸载', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capKind', 'capVersion', 'installAction', 'installStatus')),
    ('dsh-client', 'capability_invoke', '技能/插件调用', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capKind', 'capVersion', 'invokeStatus', 'durationMs', 'responseCode'))
ON DUPLICATE KEY UPDATE `event_desc` = VALUES(`event_desc`);
