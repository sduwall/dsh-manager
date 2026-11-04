-- =====================================================================
-- 客户端管控台 - 全量建表脚本（最终态）
-- 生成方式：本地库 SHOW CREATE TABLE 导出，仅含最终状态，无中间演进
-- 数据库：MySQL 5.7.28（InnoDB / utf8mb4）
-- 用途：新环境直接逐条拷贝执行即可建出完整库表及初始化数据；全脚本幂等可重复执行
-- 说明：
--   1) 所有 CREATE 均带 IF NOT EXISTS，已存在的表会被跳过；
--   2) 已剔除 AUTO_INCREMENT 当前值，便于全新环境初始化；
--   3) 明细日志表按 create_time RANGE 分区，分区边界沿用当前库最终态；
--      新环境如需按实际上线月份调整分区，请自行改对应 VALUES LESS THAN 日期。
-- =====================================================================

-- ---------------------------------------------------------------------
-- tbl_client_session_report
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_client_session_report` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `client_id` varchar(64) NOT NULL COMMENT '客户端唯一标识(硬件MAC地址)',
  `api_key` varchar(128) DEFAULT NULL COMMENT '上报携带的API Key(审计/追溯,不参与鉴权)',
  `user_id` varchar(64) DEFAULT NULL COMMENT '用户ID',
  `user_name` varchar(128) DEFAULT NULL COMMENT '用户名',
  `department` varchar(128) DEFAULT NULL COMMENT '部门',
  `tenant_id` varchar(64) DEFAULT NULL COMMENT '租户ID',
  `user_ip` varchar(45) DEFAULT NULL COMMENT '用户IP(IPv4/IPv6,支持IPv6最长45字符)',
  `client_version` varchar(32) NOT NULL COMMENT '客户端版本号',
  `login_time` datetime NOT NULL COMMENT '客户端登录时间',
  `close_time` datetime DEFAULT NULL COMMENT '客户端关闭时间;为空表示在线',
  `online_duration` bigint(20) NOT NULL DEFAULT '0' COMMENT '在线时长(秒)',
  `exception_info` text COMMENT '异常信息',
  `dsh_status` varchar(16) NOT NULL DEFAULT 'ONLINE' COMMENT '会话状态: ONLINE/CLOSED/TIMEOUT',
  `last_heartbeat_time` datetime DEFAULT NULL COMMENT '最后心跳时间',
  `report_time` datetime NOT NULL COMMENT '最后一次上报时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_client_login` (`client_id`,`login_time`),
  KEY `idx_status_heartbeat` (`dsh_status`,`last_heartbeat_time`),
  KEY `idx_client_id` (`client_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_tenant_id` (`tenant_id`),
  KEY `idx_user_ip` (`user_ip`),
  KEY `idx_login_time` (`login_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端会话主表(汇总)';

-- ---------------------------------------------------------------------
-- tbl_client_session_report_log
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_client_session_report_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '日志主键ID',
  `session_id` bigint(20) DEFAULT NULL COMMENT '关联会话主表ID(client_session_report.id)',
  `report_type` varchar(16) NOT NULL COMMENT '上报类型: LOGIN/HEARTBEAT/CLOSE/TIMEOUT',
  `client_id` varchar(64) NOT NULL COMMENT '客户端唯一标识(硬件MAC地址)',
  `api_key` varchar(128) DEFAULT NULL COMMENT '上报携带的API Key(审计/追溯,不参与鉴权)',
  `user_id` varchar(64) DEFAULT NULL COMMENT '用户ID',
  `user_name` varchar(128) DEFAULT NULL COMMENT '用户名',
  `department` varchar(128) DEFAULT NULL COMMENT '部门',
  `tenant_id` varchar(64) DEFAULT NULL COMMENT '租户ID',
  `user_ip` varchar(45) DEFAULT NULL COMMENT '用户IP(本次上报携带)',
  `client_version` varchar(32) DEFAULT NULL COMMENT '客户端版本号',
  `login_time` datetime DEFAULT NULL COMMENT '客户端登录时间',
  `close_time` datetime DEFAULT NULL COMMENT '客户端关闭时间(仅CLOSE)',
  `online_duration` bigint(20) DEFAULT NULL COMMENT '在线时长(秒)',
  `exception_info` text COMMENT '异常信息(仅CLOSE可能携带)',
  `report_time` datetime DEFAULT NULL COMMENT '客户端上报时间',
  `server_time` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '服务端接收时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间(分区键)',
  PRIMARY KEY (`id`,`create_time`),
  KEY `idx_client_login` (`client_id`,`login_time`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端上报明细日志'
/*!50100 PARTITION BY RANGE (TO_DAYS(create_time))
(PARTITION p_202608 VALUES LESS THAN (740225) ENGINE = InnoDB,
 PARTITION p_202609 VALUES LESS THAN (740255) ENGINE = InnoDB,
 PARTITION p_202610 VALUES LESS THAN (740286) ENGINE = InnoDB,
 PARTITION p_202611 VALUES LESS THAN (740316) ENGINE = InnoDB,
 PARTITION p_max VALUES LESS THAN MAXVALUE ENGINE = InnoDB) */;

-- ---------------------------------------------------------------------
-- tbl_model_info
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_model_info` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `display_model_id` varchar(128) NOT NULL COMMENT '显示模型ID(对外暴露给客户端)',
  `real_model_id` varchar(128) NOT NULL COMMENT '真实模型ID(实际路由到的模型)',
  `model_type` varchar(32) DEFAULT NULL COMMENT '模型类型(如 文本/多模态)',
  `effective_periods` varchar(255) DEFAULT NULL COMMENT '生效时间区间(每天小时,左闭右开,逗号分隔如 1-4,10-15;空=全天)',
  `remark` varchar(512) DEFAULT NULL COMMENT '备注',
  `is_enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '逻辑删除标记: 1=有效, 0=已删除',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建人',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_display_model_id` (`display_model_id`),
  KEY `idx_real_model_id` (`real_model_id`),
  KEY `idx_enabled_create` (`is_enabled`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模型信息表(显示模型与真实模型映射)';

-- ---------------------------------------------------------------------
-- tbl_release_note
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_release_note` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `dsh_version` varchar(32) NOT NULL COMMENT '版本号(x.y.z, 如 0.3.10), 全局唯一(规避保留字 status/version)',
  `dsh_title` varchar(128) DEFAULT NULL COMMENT '版本标题(如 插件生态与稳定性更新)(规避保留字 title)',
  `release_date` date DEFAULT NULL COMMENT '发布日期(展示用)',
  `dsh_content_md` text COMMENT '更新内容 Markdown 原文(分节约定: 新增功能/修复/其他变动)(规避保留字 content)',
  `dsh_status` varchar(16) NOT NULL DEFAULT 'DRAFT' COMMENT '状态: DRAFT草稿/PUBLISHED已发布/OFFLINE已下线(规避保留字 status)',
  `publish_time` datetime DEFAULT NULL COMMENT '发布时间(下线后保留最近一次发布时间)',
  `is_enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '逻辑删除标记: 1=有效, 0=已删除',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建人',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dsh_version` (`dsh_version`),
  KEY `idx_dsh_status_publish` (`dsh_status`,`publish_time`),
  KEY `idx_dsh_enabled_status` (`is_enabled`,`dsh_status`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本发布说明表(设置-版本情况)';

-- 版本发布说明样例（原 Flyway V6 种子；迁移至本脚本自包含，幂等可重复执行）
INSERT IGNORE INTO `tbl_release_note`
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
    NOW();

-- ---------------------------------------------------------------------
-- tbl_feedback
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_feedback` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `rating` tinyint(4) NOT NULL COMMENT '评分 1~5(1很糟糕/2不满意/3一般般/4满意/5超级赞)',
  `rating_label` varchar(16) DEFAULT NULL COMMENT '评分文案快照',
  `dsh_content` varchar(1000) DEFAULT NULL COMMENT '意见建议(选填, ≤500 字)(规避保留字 content)',
  `issue_types` varchar(128) DEFAULT NULL COMMENT '问题类型(逗号分隔枚举, 低分场景归类)',
  `dsh_contact` varchar(64) DEFAULT NULL COMMENT '联系方式(选填, 便于回访)(规避保留字 contact)',
  `client_version` varchar(64) DEFAULT NULL COMMENT '提交方版本号',
  `dsh_source` varchar(16) NOT NULL DEFAULT 'WEB' COMMENT '来源: WEB管控台/CLIENT客户端(规避保留字 source)',
  `env_info` varchar(1000) DEFAULT NULL COMMENT '环境信息(UA/分辨率/页面地址, 由提交端采集)',
  `dsh_ip` varchar(64) DEFAULT NULL COMMENT '提交端IP(X-Forwarded-For 首段)(规避保留字 ip)',
  `dsh_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '处理状态: PENDING待处理/PROCESSING处理中/DONE已处理(规避保留字 status)',
  `fingerprint` varchar(64) DEFAULT NULL COMMENT '幂等键(前端生成, 30 分钟内去重)',
  `user_id` varchar(64) DEFAULT NULL COMMENT '用户ID(参考 tbl_client_session_report)',
  `user_name` varchar(128) DEFAULT NULL COMMENT '用户名(参考 tbl_client_session_report)',
  `department` varchar(128) DEFAULT NULL COMMENT '部门(参考 tbl_client_session_report)',
  `tenant_id` varchar(64) DEFAULT NULL COMMENT '租户ID(参考 tbl_client_session_report)',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建人(共享Token下为配置账号)',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fingerprint` (`fingerprint`),
  KEY `idx_create_time` (`create_time`),
  KEY `idx_rating_create` (`rating`,`create_time`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_tenant_id` (`tenant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='意见反馈表(设置-意见反馈)';

-- ---------------------------------------------------------------------
-- tbl_api_rate_limit
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_api_rate_limit` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `dsh_name` varchar(128) NOT NULL COMMENT '规则名称',
  `dsh_path_pattern` varchar(255) NOT NULL COMMENT 'Ant 风格路径匹配',
  `dsh_scope` varchar(16) NOT NULL COMMENT '限流维度 IP/TOKEN/CLIENT/GLOBAL',
  `dsh_limit_count` int(11) NOT NULL COMMENT '窗口内最大请求数',
  `dsh_window_seconds` int(11) NOT NULL COMMENT '限流窗口(秒)',
  `dsh_enabled` int(11) NOT NULL DEFAULT '1' COMMENT '1-启用 0-停用',
  `create_by` varchar(64) DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_path` (`dsh_path_pattern`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局 API 限流规则';

-- ---------------------------------------------------------------------
-- tbl_api_rate_limit_setting
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_api_rate_limit_setting` (
  `id` bigint(20) NOT NULL COMMENT '单行配置固定主键=1',
  `dsh_fallback` varchar(16) NOT NULL DEFAULT 'DB' COMMENT 'DB/LOCAL',
  `dsh_node_count` int(11) NOT NULL DEFAULT '1' COMMENT 'LOCAL 时集群机器数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局限流兜底设置(单行)';

-- 限流兜底设置种子（单行 id=1；原 20260901/tables.sql 种子，迁移至本脚本自包含，幂等可重复执行）
INSERT IGNORE INTO `tbl_api_rate_limit_setting` (`id`, `dsh_fallback`, `dsh_node_count`)
VALUES (1, 'DB', 1);

-- ---------------------------------------------------------------------
-- tbl_api_rate_limit_counter
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_api_rate_limit_counter` (
  `scope_key` varchar(255) NOT NULL COMMENT '限流计数键(维度)',
  `bucket_start` bigint(20) NOT NULL COMMENT '窗口起始 epoch 秒',
  `window_seconds` int(11) NOT NULL COMMENT '限流窗口(秒)',
  `cnt` int(11) NOT NULL DEFAULT '1' COMMENT '当前窗口计数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`scope_key`,`bucket_start`),
  KEY `idx_bucket` (`bucket_start`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='API 限流 DB 兜底计数(固定窗口)';

-- ---------------------------------------------------------------------
-- tbl_track_config
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_config` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `app_id` varchar(64) NOT NULL COMMENT '应用标识，SDK 按 appId 拉取配置',
  `dsh_event` varchar(128) NOT NULL COMMENT '事件名，与上报 event 字段一致（event 为内部保留字，列名加 dsh_ 前缀）',
  `event_desc` varchar(255) DEFAULT NULL COMMENT '事件中文说明，仅后台展示',
  `enabled` tinyint(4) NOT NULL DEFAULT '1' COMMENT '事件开关：1-采集 0-关闭（SDK 本地判断，关闭直接丢弃）',
  `sample_rate` decimal(5,4) NOT NULL DEFAULT '1.0000' COMMENT '采样率 [0,1]，SDK 本地随机采样，1=全采',
  `allow_dimensions` json DEFAULT NULL COMMENT '允许采集的维度白名单，JSON 数组；NULL=不限制',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_app_event` (`app_id`,`dsh_event`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点配置元数据（事件开关/采样率/维度白名单）';

-- ---------------------------------------------------------------------
-- tbl_track_events
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_events` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '自增主键，消费位点依据',
  `message_id` varchar(64) NOT NULL COMMENT '客户端 UUID，幂等键',
  `dsh_type` varchar(32) NOT NULL DEFAULT 'track' COMMENT 'Segment 类型：track/page/identify/screen（type 为内部保留字）',
  `entry_key` varchar(128) NOT NULL COMMENT '事件名（entry_key，原 event）',
  `app_id` varchar(64) DEFAULT NULL COMMENT '应用标识',
  `user_id` varchar(64) DEFAULT NULL COMMENT '登录用户 id',
  `user_name` varchar(128) DEFAULT NULL COMMENT '用户名称',
  `tenant_id` varchar(64) NOT NULL DEFAULT '' COMMENT '租户 id，空串表示全局共享',
  `tenant_name` varchar(128) DEFAULT NULL COMMENT '租户名称',
  `client_id` varchar(128) NOT NULL COMMENT '客户端机器标识（必填）',
  `client_ip` varchar(64) NOT NULL COMMENT '客户端 IP（必填）',
  `anonymous_id` varchar(64) DEFAULT NULL COMMENT '匿名标识，未登录时使用',
  `event_time` datetime NOT NULL COMMENT '事件发生时间（客户端 timestamp）',
  `dsh_context` json DEFAULT NULL COMMENT '公共上下文：设备/页面/版本等（context 为内部保留字）',
  `entry_detail` json DEFAULT NULL COMMENT '业务自定义维度 JSON（entry_detail，原 properties）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '服务端落库时间，清理任务依据',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_event_ct` (`entry_key`,`create_time`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='原始埋点明细（保留 90 天，禁止看板直接聚合查询）';

-- ---------------------------------------------------------------------
-- tbl_track_consumer_offset
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_consumer_offset` (
  `consumer_name` varchar(64) NOT NULL COMMENT '消费任务名，主键',
  `last_read_id` bigint(20) NOT NULL DEFAULT '0' COMMENT '已消费到的 tbl_track_events.id',
  `last_run_time` datetime DEFAULT NULL COMMENT '上次消费时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`consumer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点消费位点（断点续消费）';

-- ---------------------------------------------------------------------
-- 埋点初始化数据（事件配置 + 消费位点；INSERT 均 ON DUPLICATE KEY，幂等可重复执行）
-- 与建表配套：tbl_track_config / tbl_track_consumer_offset
-- ---------------------------------------------------------------------
INSERT INTO `tbl_track_consumer_offset` (`consumer_name`, `last_read_id`)
VALUES ('capability_dashboard', 0),
       ('feedback_collect', 0)
ON DUPLICATE KEY UPDATE `last_read_id` = VALUES(`last_read_id`);

INSERT INTO `tbl_track_config` (`app_id`, `dsh_event`, `event_desc`, `enabled`, `sample_rate`, `allow_dimensions`)
VALUES
    ('dsh-client', 'user_feedback', '用户反馈提交', 1, 1.0000,
     JSON_ARRAY('rating', 'content', 'issueTypes', 'contact', 'clientVersion', 'envInfo', 'department')),
    ('dsh-client', 'plugin_market_install', '插件市场插件安装', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion', 'installStatus')),
    ('dsh-client', 'plugin_market_uninstall', '插件市场插件卸载', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion')),
    ('dsh-client', 'plugin_market_invoke', '插件市场插件调用', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion', 'invokeStatus', 'durationMs', 'responseCode')),
    ('dsh-client', 'skillhub_skill_install', 'skillhub技能安装', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion', 'installStatus')),
    ('dsh-client', 'skillhub_skill_uninstall', 'skillhub技能卸载', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion')),
    ('dsh-client', 'skillhub_skill_invoke', 'skillhub技能调用', 1, 1.0000,
     JSON_ARRAY('capCode', 'capName', 'capVersion', 'invokeStatus', 'durationMs', 'responseCode')),
    ('dsh-client', 'local_plugin_upload', '本地插件上传', 1, 1.0000,
     JSON_ARRAY('capName', 'capVersion', 'capDesc')),
    ('dsh-client', 'local_skill_upload', '本地技能上传', 1, 1.0000,
     JSON_ARRAY('capName', 'capVersion', 'capDesc')),
    ('dsh-client', 'plugin_install_detail', '插件安装详情', 1, 1.0000,
     JSON_ARRAY('capNames')),
    ('dsh-client', 'skill_install_detail', '技能安装详情', 1, 1.0000,
     JSON_ARRAY('capNames')),
    ('dsh-client', 'client_app_download', '客户端下载量', 1, 1.0000,
     JSON_ARRAY('version'))
ON DUPLICATE KEY UPDATE `event_desc` = VALUES(`event_desc`), `allow_dimensions` = VALUES(`allow_dimensions`);
-- tbl_plugin_info
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_info` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL,
  `cap_name` varchar(128) NOT NULL,
  `cap_version` varchar(32) NOT NULL DEFAULT '1.0.0',
  `cap_description` varchar(500) DEFAULT NULL,
  `cap_icon` varchar(500) DEFAULT NULL,
  `cap_enabled` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-启用 0-禁用',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_name_code` (`cap_name`,`cap_code`),
  KEY `idx_cap_code` (`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件原信息（基础信息）';

-- 插件原信息种子（原 Flyway V10 种子；迁移至本脚本自包含，幂等可重复执行）
INSERT IGNORE INTO `tbl_plugin_info` (`cap_code`, `cap_name`, `cap_version`, `cap_description`) VALUES
('cap-plugin-01','安全扫描',   '2.3.1','终端安全漏洞与基线扫描'),
('cap-plugin-02','文件加密',   '1.8.0','敏感文件透明加密与权限管控'),
('cap-plugin-03','屏幕水印',   '3.0.2','屏幕动态水印防截屏泄露'),
('cap-plugin-04','远程协助',   '2.1.5','远程桌面协助与审计'),
('cap-plugin-05','打印管控',   '1.4.0','打印行为管控与水印'),
('cap-plugin-06','外设管控',   '2.0.1','U 盘等外设接入管控'),
('cap-plugin-07','流量审计',   '1.6.3','网络流量审计与告警'),
('cap-plugin-08','病毒查杀',   '4.2.0','实时病毒查杀引擎'),
('cap-plugin-09','漏洞修复',   '2.5.4','系统漏洞检测与修复'),
('cap-plugin-10','合规基线',   '1.2.2','等保合规基线核查'),
('cap-plugin-11','数据防泄',   '3.1.0','DLP 数据防泄露'),
('cap-plugin-12','终端防火墙', '2.2.1','主机级防火墙策略');

-- ---------------------------------------------------------------------
-- tbl_plugin_install_log
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_install_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `ins_op` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-安装 0-卸载',
  `install_status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-成功 0-失败',
  `install_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `uninstall_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `stat_date` date GENERATED ALWAYS AS (cast(`install_time` as date)) STORED,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_tenant_id` (`tenant_id`),
  KEY `idx_client_id` (`client_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_time_op` (`install_time`,`ins_op`,`install_status`),
  KEY `idx_cap_time` (`cap_code`,`install_time`,`ins_op`,`install_status`),
  KEY `idx_stat_date` (`stat_date`,`ins_op`,`install_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件安装事件日志';

-- ---------------------------------------------------------------------
-- tbl_plugin_invoke_log
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_invoke_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `invoke_status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-成功 0-失败',
  `duration_ms` int(11) DEFAULT NULL,
  `response_code` varchar(16) DEFAULT NULL,
  `invoke_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `stat_date` date GENERATED ALWAYS AS (cast(`invoke_time` as date)) STORED,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_tenant_id` (`tenant_id`),
  KEY `idx_client_id` (`client_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_time_st` (`invoke_time`,`invoke_status`),
  KEY `idx_cap_time` (`cap_code`,`invoke_time`,`invoke_status`),
  KEY `idx_stat_date` (`stat_date`,`invoke_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件调用事件日志';

-- ---------------------------------------------------------------------
-- tbl_plugin_client_usage
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_client_usage` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL,
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `is_used` tinyint(4) NOT NULL DEFAULT '0' COMMENT '当前是否在使用(已装/启用)',
  `is_called` tinyint(4) NOT NULL DEFAULT '0' COMMENT '当前是否在调用',
  `last_active_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_client_cap` (`client_id`,`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件客户端当前在用/调用快照';

-- ---------------------------------------------------------------------
-- tbl_skill_info
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_info` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL,
  `cap_name` varchar(128) NOT NULL,
  `cap_version` varchar(32) NOT NULL DEFAULT '1.0.0',
  `cap_description` varchar(500) DEFAULT NULL,
  `cap_icon` varchar(500) DEFAULT NULL,
  `cap_enabled` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-启用 0-禁用',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_name_code` (`cap_name`,`cap_code`),
  KEY `idx_cap_code` (`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能原信息（基础信息）';

-- 技能原信息种子（原 Flyway V10 种子；迁移至本脚本自包含，幂等可重复执行）
INSERT IGNORE INTO `tbl_skill_info` (`cap_code`, `cap_name`, `cap_version`, `cap_description`) VALUES
('cap-skill-01','智能问答', '1.0.0','基于知识库的智能问答'),
('cap-skill-02','文档总结', '1.0.0','长文档自动摘要'),
('cap-skill-03','代码生成', '1.0.0','辅助代码生成与补全'),
('cap-skill-04','语音转写', '1.0.0','语音实时转写文字'),
('cap-skill-05','图片识别', '1.0.0','图像内容识别理解'),
('cap-skill-06','翻译助手', '1.0.0','多语种文本翻译'),
('cap-skill-07','会议纪要', '1.0.0','会议语音转纪要'),
('cap-skill-08','知识检索', '1.0.0','企业知识库检索'),
('cap-skill-09','流程审批', '1.0.0','审批流程自动化'),
('cap-skill-10','报表生成', '1.0.0','数据报表自动生成'),
('cap-skill-11','邮件草拟', '1.0.0','邮件智能草拟'),
('cap-skill-12','日程安排', '1.0.0','智能日程编排');

-- ---------------------------------------------------------------------
-- tbl_skill_install_log
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_install_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `ins_op` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-安装 0-卸载',
  `install_status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-成功 0-失败',
  `install_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `uninstall_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `stat_date` date GENERATED ALWAYS AS (cast(`install_time` as date)) STORED,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_tenant_id` (`tenant_id`),
  KEY `idx_client_id` (`client_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_time_op` (`install_time`,`ins_op`,`install_status`),
  KEY `idx_cap_time` (`cap_code`,`install_time`,`ins_op`,`install_status`),
  KEY `idx_stat_date` (`stat_date`,`ins_op`,`install_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能安装事件日志';

-- ---------------------------------------------------------------------
-- tbl_skill_invoke_log
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_invoke_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `invoke_status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-成功 0-失败',
  `duration_ms` int(11) DEFAULT NULL,
  `response_code` varchar(16) DEFAULT NULL,
  `invoke_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `stat_date` date GENERATED ALWAYS AS (cast(`invoke_time` as date)) STORED,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_tenant_id` (`tenant_id`),
  KEY `idx_client_id` (`client_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_time_st` (`invoke_time`,`invoke_status`),
  KEY `idx_cap_time` (`cap_code`,`invoke_time`,`invoke_status`),
  KEY `idx_stat_date` (`stat_date`,`invoke_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能调用事件日志';

-- ---------------------------------------------------------------------
-- tbl_skill_client_usage
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_client_usage` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL,
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `is_used` tinyint(4) NOT NULL DEFAULT '0' COMMENT '当前是否在使用(已装/启用)',
  `is_called` tinyint(4) NOT NULL DEFAULT '0' COMMENT '当前是否在调用',
  `last_active_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_client_cap` (`client_id`,`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能客户端当前在用/调用快照';


-- ---------------------------------------------------------------------
-- tbl_config_sync（客户端配置云同步，仅存密文，服务端不解密）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_config_sync` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `client_id` varchar(64) NOT NULL,
  `device_id` varchar(128) NOT NULL,
  `algorithm` varchar(32) NOT NULL,
  `nonce` varchar(256) NOT NULL,
  `cipher_text` mediumtext NOT NULL,
  `version` varchar(16) NOT NULL,
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_client_device` (`client_id`,`device_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端配置云同步（仅存密文，服务端不解密）';

-- ---------------------------------------------------------------------
-- tbl_plugin_catalog（插件/技能/Recipe 市场目录，运营可维护）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_catalog` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL COMMENT '能力唯一码，如 dsh-wall-notifier（与上报 capCode 对应）',
  `name` varchar(128) NOT NULL,
  `description` varchar(512) DEFAULT '' COMMENT '一句话简介',
  `cap_type` varchar(16) NOT NULL DEFAULT 'PLUGIN' COMMENT 'PLUGIN / SKILL / RECIPE',
  `version` varchar(32) NOT NULL DEFAULT '1.0.0',
  `author` varchar(64) DEFAULT '' COMMENT '维护者',
  `download_url` varchar(512) DEFAULT '' COMMENT '获取地址（git / npm / 市场详情页）',
  `install_spec` varchar(255) DEFAULT '' COMMENT '可安装的 pnpm 依赖规格（npm 包名 / git+URL#path:子目录 / file:路径）；为空=不可一键安装',
  `install_method` varchar(32) DEFAULT 'market' COMMENT 'market / npm / git / manual / server（server=由管控端存储分发）',
  `tags` varchar(255) DEFAULT '' COMMENT '逗号分隔标签',
  `cover` varchar(512) DEFAULT '' COMMENT '封面图 URL',
  `status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1=上架 0=下架',
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cap_code` (`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件/技能/Recipe 市场目录（运营可维护，服务端不自动改）';

-- ---------------------------------------------------------------------
-- tbl_plugin_setting（插件分发设置：源 registry 基址 / 本地存储根目录）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_setting` (
  `setting_key` varchar(64) NOT NULL COMMENT '设置键',
  `setting_value` varchar(512) DEFAULT '' COMMENT '设置值',
  `remark` varchar(255) DEFAULT '' COMMENT '说明',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`setting_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件分发设置（源地址/存储路径）';

-- ---------------------------------------------------------------------
-- tbl_plugin_package（插件包本地存储元数据：落盘路径 + SHA-256）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_package` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(128) NOT NULL,
  `version` varchar(64) NOT NULL,
  `file_name` varchar(255) NOT NULL,
  `storage_path` varchar(512) NOT NULL,
  `size_bytes` bigint(20) DEFAULT '0',
  `checksum` varchar(128) DEFAULT '' COMMENT 'SHA-256',
  `source_type` varchar(32) DEFAULT 'upload' COMMENT 'upload/mirror',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cap_ver` (`cap_code`,`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件包本地存储元数据';
