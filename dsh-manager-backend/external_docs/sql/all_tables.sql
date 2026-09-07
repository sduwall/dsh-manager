-- =====================================================================
-- 客户端管控台 - 全量建表脚本（最终态）
-- 生成方式：本地库 SHOW CREATE TABLE 导出，仅含最终状态，无中间演进
-- 数据库：MySQL 8.0（InnoDB / utf8mb4）
-- 用途：新环境直接逐条拷贝执行即可建出完整库表；全脚本幂等可重复执行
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
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '??',
  `app_id` varchar(64) NOT NULL COMMENT '?????SDK ? appId ????',
  `dsh_event` varchar(128) NOT NULL COMMENT '??????? event ?????event ?????????? dsh_ ???',
  `event_desc` varchar(255) DEFAULT NULL COMMENT '????????????',
  `enabled` tinyint(4) NOT NULL DEFAULT '1' COMMENT '?????1-?? 0-???SDK ????????????',
  `sample_rate` decimal(5,4) NOT NULL DEFAULT '1.0000' COMMENT '??? [0,1]?SDK ???????1=??',
  `allow_dimensions` json DEFAULT NULL COMMENT '???????????JSON ???NULL=???',
  `remark` varchar(500) DEFAULT NULL COMMENT '??',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '????',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '????',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_app_event` (`app_id`,`dsh_event`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='????????????/???/??????';

-- ---------------------------------------------------------------------
-- tbl_track_events
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_events` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '???????????',
  `message_id` varchar(64) NOT NULL COMMENT '??? UUID????',
  `dsh_type` varchar(32) NOT NULL DEFAULT 'track' COMMENT 'Segment ???track/page/identify/screen?type ???????',
  `entry_key` varchar(128) NOT NULL COMMENT '事件名(entry_key，原 event)',
  `app_id` varchar(64) DEFAULT NULL COMMENT '????',
  `user_id` varchar(64) DEFAULT NULL COMMENT '???? id',
  `user_name` varchar(128) DEFAULT NULL COMMENT '????',
  `tenant_id` varchar(64) NOT NULL DEFAULT '' COMMENT '?? id?????????',
  `tenant_name` varchar(128) DEFAULT NULL COMMENT '????',
  `client_id` varchar(128) NOT NULL COMMENT '???????????',
  `client_ip` varchar(64) NOT NULL COMMENT '??? IP????',
  `anonymous_id` varchar(64) DEFAULT NULL COMMENT '???????????',
  `event_time` datetime NOT NULL COMMENT '?????????? timestamp?',
  `dsh_context` json DEFAULT NULL COMMENT '????????/??/????context ???????',
  `entry_detail` json DEFAULT NULL COMMENT '业务自定义维度 JSON(entry_detail，原 properties)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '??????????????',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_event_ct` (`entry_key`,`create_time`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='????????? 90 ?????????????';

-- ---------------------------------------------------------------------
-- tbl_track_consumer_offset
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_track_consumer_offset` (
  `consumer_name` varchar(64) NOT NULL COMMENT '????????',
  `last_read_id` bigint(20) NOT NULL DEFAULT '0' COMMENT '????? tbl_track_events.id',
  `last_run_time` datetime DEFAULT NULL COMMENT '??????',
  `remark` varchar(255) DEFAULT NULL COMMENT '??',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '????',
  PRIMARY KEY (`consumer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='?????????????';

-- ---------------------------------------------------------------------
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
  UNIQUE KEY `uk_name_code` (`cap_name`,`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件原信息（基础信息）';

-- ---------------------------------------------------------------------
-- tbl_plugin_install_log
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_install_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '??ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `ins_op` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-安装 0-卸载',
  `install_status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-成功 0-失败',
  `install_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `uninstall_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_tenant_id` (`tenant_id`),
  KEY `idx_client_id` (`client_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_time_op` (`install_time`,`ins_op`,`install_status`),
  KEY `idx_cap_time` (`cap_code`,`install_time`,`ins_op`,`install_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件安装事件日志';

-- ---------------------------------------------------------------------
-- tbl_plugin_invoke_log
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_invoke_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '??ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `invoke_status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-成功 0-失败',
  `duration_ms` int(11) DEFAULT NULL,
  `response_code` varchar(16) DEFAULT NULL,
  `invoke_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_tenant_id` (`tenant_id`),
  KEY `idx_client_id` (`client_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_time_st` (`invoke_time`,`invoke_status`),
  KEY `idx_cap_time` (`cap_code`,`invoke_time`,`invoke_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件调用事件日志';

-- ---------------------------------------------------------------------
-- tbl_plugin_client_usage
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_plugin_client_usage` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL,
  `tenant_id` varchar(64) DEFAULT '' COMMENT '??ID',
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
  UNIQUE KEY `uk_name_code` (`cap_name`,`cap_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能原信息（基础信息）';

-- ---------------------------------------------------------------------
-- tbl_skill_install_log
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_install_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '??ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `ins_op` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-安装 0-卸载',
  `install_status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-成功 0-失败',
  `install_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `uninstall_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_tenant_id` (`tenant_id`),
  KEY `idx_client_id` (`client_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_time_op` (`install_time`,`ins_op`,`install_status`),
  KEY `idx_cap_time` (`cap_code`,`install_time`,`ins_op`,`install_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能安装事件日志';

-- ---------------------------------------------------------------------
-- tbl_skill_invoke_log
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_invoke_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '??ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `invoke_status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1-成功 0-失败',
  `duration_ms` int(11) DEFAULT NULL,
  `response_code` varchar(16) DEFAULT NULL,
  `invoke_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`message_id`),
  KEY `idx_tenant_id` (`tenant_id`),
  KEY `idx_client_id` (`client_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_time_st` (`invoke_time`,`invoke_status`),
  KEY `idx_cap_time` (`cap_code`,`invoke_time`,`invoke_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能调用事件日志';

-- ---------------------------------------------------------------------
-- tbl_skill_client_usage
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_skill_client_usage` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL,
  `tenant_id` varchar(64) DEFAULT '' COMMENT '??ID',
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

