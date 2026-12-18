-- =====================================================================
-- 集成测试专用库自举脚本（testdb_it）
--
-- 背景：
--   集成测试（mvn -Pit test）此前直接连开发库 testdb，而测试脚本
--   （db/V*.sql）普遍带 DROP TABLE 语义 —— 跑一次 IT 会重建业务表，
--   连带两处严重后果：
--     1) 开发库里的真实用户数据被清空（如 feedback 表被 DROP 后自增归 1，
--        真实反馈与附件一并丢失）；
--     2) 主表重建后自增归 1，而从表（tbl_feedback_reply / tbl_feedback_attachment）
--        用 CREATE TABLE IF NOT EXISTS 不重建、旧行留存 —— 新反馈复用旧 ID，
--        昨天的回复行会挂到今天真实用户的反馈下（管控端看到「集成测试管理员
--        自动回复了真实用户反馈」）。
--
-- 方案：
--   IT 改连独立库 testdb_it，与开发库物理隔离；本脚本负责一次性建出
--   该库所需的全部表，使「克隆仓库 → 起 MySQL → 跑 IT」零额外准备。
--
-- 用法（在项目根 dsh-manager/ 下执行）：
--   docker exec -i mysql5 mysql --default-character-set=utf8mb4 -uroot -p"$DSH_DB_PASSWORD" \
--     < dsh-manager-backend/external_docs/sql/it_bootstrap.sql
--
-- 说明：
--   1) 表结构取自开发库 mysqldump --no-data 导出，与开发库零差异，
--      避免手写 DDL 与真实结构漂移（曾出现过缺 dsh_scope / crt_usr_id
--      / remark 等列导致上下文加载失败）。
--   2) 本脚本只建表不灌业务数据；测试数据由各 *IT 的 @Sql 按需重建，
--      彼此隔离在 testdb_it 内。
--   3) 可重复执行：头部先 DROP DATABASE 重建隔离库，表随之全新创建。
--      若本机此前导入过旧版本、库里残留旧结构导致导入后仍缺列，先手动
--      DROP DATABASE testdb_it; 再执行本脚本，避免旧表未被覆盖。
-- =====================================================================

DROP DATABASE IF EXISTS testdb_it;
CREATE DATABASE testdb_it DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE testdb_it;

CREATE TABLE `tbl_api_rate_limit` (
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

CREATE TABLE `tbl_api_rate_limit_counter` (
  `scope_key` varchar(255) NOT NULL COMMENT '限流计数键(维度)',
  `bucket_start` bigint(20) NOT NULL COMMENT '窗口起始 epoch 秒',
  `window_seconds` int(11) NOT NULL COMMENT '限流窗口(秒)',
  `cnt` int(11) NOT NULL DEFAULT '1' COMMENT '当前窗口计数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`scope_key`,`bucket_start`),
  KEY `idx_bucket` (`bucket_start`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='API 限流 DB 兜底计数(固定窗口)';

CREATE TABLE `tbl_api_rate_limit_setting` (
  `id` bigint(20) NOT NULL COMMENT '单行配置固定主键=1',
  `dsh_fallback` varchar(16) NOT NULL DEFAULT 'DB' COMMENT 'DB/LOCAL',
  `dsh_node_count` int(11) NOT NULL DEFAULT '1' COMMENT 'LOCAL 时集群机器数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局限流兜底设置(单行)';

CREATE TABLE `tbl_app_package` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `dsh_version` varchar(32) NOT NULL COMMENT '版本号，如 0.0.6',
  `os` varchar(16) NOT NULL COMMENT 'windows/macos/linux',
  `arch` varchar(16) NOT NULL DEFAULT '' COMMENT 'x86_64/aarch64/universal，空串表示通用包',
  `file_name` varchar(255) NOT NULL COMMENT '原始文件名，保留真实安装后缀',
  `storage_path` varchar(512) NOT NULL COMMENT '服务端落盘路径',
  `file_size` bigint(20) NOT NULL DEFAULT '0' COMMENT '文件字节数',
  `sha256` char(64) NOT NULL DEFAULT '' COMMENT '上传时流式计算的包摘要',
  `dsh_status` varchar(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/OFFLINE',
  `notes` varchar(2000) DEFAULT NULL COMMENT '本次更新说明',
  `mandatory` tinyint(4) NOT NULL DEFAULT '0' COMMENT '是否强制更新',
  `create_by` varchar(64) DEFAULT NULL COMMENT '上传人',
  `create_by_name` varchar(128) DEFAULT NULL COMMENT '上传人显示名（OIDC name / preferred_username）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_by` varchar(64) DEFAULT NULL COMMENT '最后操作人的 OIDC sub',
  `update_by_name` varchar(128) DEFAULT NULL COMMENT '最后操作人显示名',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_app_pkg` (`dsh_version`,`os`,`arch`),
  KEY `idx_status_platform` (`dsh_status`,`os`,`arch`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COMMENT='客户端安装包分发（按版本与平台）';

CREATE TABLE `tbl_app_package_download_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '客户端上报的幂等键（重试/断点续传去重；直连下载为 NULL）',
  `package_id` bigint(20) NOT NULL COMMENT 'tbl_app_package.id',
  `dsh_version` varchar(32) NOT NULL COMMENT '下载时的版本快照',
  `os` varchar(16) NOT NULL DEFAULT '' COMMENT '下载时的平台快照',
  `arch` varchar(16) NOT NULL DEFAULT '' COMMENT '下载时的架构快照',
  `file_name` varchar(255) DEFAULT NULL COMMENT '下载时的文件名快照',
  `user_sub` varchar(64) NOT NULL DEFAULT '' COMMENT 'OIDC access_token 的 sub（稳定标识）',
  `user_name` varchar(128) DEFAULT NULL COMMENT 'OIDC name / preferred_username',
  `client_id` varchar(128) NOT NULL DEFAULT '' COMMENT '发起下载的 OIDC 客户端',
  `client_ip` varchar(64) NOT NULL DEFAULT '' COMMENT '来源 IP',
  `user_agent` varchar(512) DEFAULT NULL COMMENT '客户端 UA',
  `download_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_app_pkg_dl_msg` (`message_id`),
  KEY `idx_app_pkg_dl_time` (`download_time`),
  KEY `idx_app_pkg_dl_user` (`user_sub`),
  KEY `idx_app_pkg_dl_pkg` (`package_id`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COMMENT='客户端安装包下载记录（真实用户）';

CREATE TABLE `tbl_client_session_report` (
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
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COMMENT='客户端会话主表(汇总)';

CREATE TABLE `tbl_client_session_report_log` (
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
  KEY `idx_create_time` (`create_time`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COMMENT='客户端上报明细日志'
/*!50100 PARTITION BY RANGE (TO_DAYS(create_time))
(PARTITION p_202608 VALUES LESS THAN (740225) ENGINE = InnoDB,
 PARTITION p_202609 VALUES LESS THAN (740255) ENGINE = InnoDB,
 PARTITION p_max VALUES LESS THAN MAXVALUE ENGINE = InnoDB) */;

CREATE TABLE `tbl_config_sync` (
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
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COMMENT='客户端配置云同步（仅存密文，服务端不解密）';

CREATE TABLE `tbl_dict` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `dict_type_code` varchar(50) NOT NULL COMMENT '配置名称/编码',
  `dict_value` varchar(100) NOT NULL COMMENT '配置值（纯字符串）',
  `dict_type_name` varchar(50) NOT NULL COMMENT '块名，相同值归为一个块',
  `crt_usr_id` varchar(50) DEFAULT NULL COMMENT '创建人ID',
  `crt_usr` varchar(50) DEFAULT NULL COMMENT '创建人',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `deleted` tinyint(1) NOT NULL DEFAULT '0' COMMENT '0 有效 / 1 已删除',
  `upt_usr_id` varchar(50) DEFAULT NULL COMMENT '更新人ID',
  `upt_usr` varchar(255) DEFAULT NULL COMMENT '更新人',
  PRIMARY KEY (`id`),
  KEY `idx_dict_type_code` (`dict_type_code`),
  KEY `idx_dict_value` (`dict_value`),
  KEY `idx_dict_type_name_code` (`dict_type_name`,`dict_type_code`,`deleted`),
  KEY `idx_dict_deleted_id` (`deleted`,`id`)
) ENGINE=InnoDB AUTO_INCREMENT=13 DEFAULT CHARSET=utf8mb4 COMMENT='通用配置字典（按 dict_type_name 分块）';

CREATE TABLE `tbl_dict_his` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `version` bigint(20) NOT NULL COMMENT '本次保存产生的版本号',
  `dict_id` bigint(20) DEFAULT NULL COMMENT 'tbl_dict.id',
  `dict_type_code` varchar(50) NOT NULL COMMENT '配置名称',
  `dict_type_name` varchar(50) DEFAULT NULL COMMENT '块名',
  `old_value` varchar(100) DEFAULT NULL COMMENT '变更前值',
  `new_value` varchar(100) DEFAULT NULL COMMENT '变更后值',
  `operation` varchar(20) NOT NULL DEFAULT 'UPDATE' COMMENT 'UPDATE/INSERT/DELETE/ROLLBACK',
  `upt_usr_id` varchar(50) DEFAULT NULL COMMENT '操作人ID',
  `upt_usr` varchar(255) DEFAULT NULL COMMENT '操作人',
  `create_time` datetime DEFAULT NULL COMMENT '变更时间',
  PRIMARY KEY (`id`),
  KEY `idx_his_version` (`version`,`id`),
  KEY `idx_his_code` (`dict_type_code`,`id`),
  KEY `idx_his_time` (`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COMMENT='通用配置行级变更历史（含旧值新值）';

CREATE TABLE `tbl_dict_version` (
  `id` bigint(20) NOT NULL COMMENT '固定为 1',
  `version` bigint(20) NOT NULL DEFAULT '0' COMMENT '全局单调递增版本号',
  `update_time` datetime DEFAULT NULL COMMENT '最后自增时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通用配置全局版本号（单行）';

CREATE TABLE `tbl_feedback` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `rating` tinyint(4) NOT NULL COMMENT '评分 1~5(1很糟糕/2不满意/3一般般/4满意/5超级赞)',
  `rating_label` varchar(16) DEFAULT NULL COMMENT '评分文案快照',
  `dsh_content` varchar(1000) DEFAULT NULL COMMENT '意见建议(选填, ≤500 字)(规避保留字 content)',
  `issue_types` varchar(128) DEFAULT NULL COMMENT '问题类型(逗号分隔枚举, 低分场景归类)',
  `dsh_feedback_type` varchar(24) DEFAULT NULL COMMENT '反馈类型: ISSUE问题/SUGGESTION建议/EXPERIENCE体验/OTHER其他',
  `dsh_severity` varchar(16) DEFAULT NULL COMMENT '严重程度: MINOR轻微/NORMAL一般/MAJOR严重/BLOCKER阻塞',
  `module_path` varchar(128) DEFAULT NULL COMMENT '模块/页面定位(用户填写发生问题的功能页面)',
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
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COMMENT='意见反馈表(设置-意见反馈)';

CREATE TABLE `tbl_feedback_attachment` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `feedback_id` bigint(20) NOT NULL COMMENT '所属反馈ID',
  `user_id` varchar(64) DEFAULT NULL COMMENT '上传者OIDC sub',
  `file_name` varchar(255) NOT NULL COMMENT '原始文件名(展示用)',
  `storage_path` varchar(512) NOT NULL COMMENT '磁盘相对路径(相对附件根目录)',
  `content_type` varchar(64) DEFAULT NULL COMMENT 'MIME类型',
  `file_size` bigint(20) NOT NULL DEFAULT '0' COMMENT '文件字节数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  PRIMARY KEY (`id`),
  KEY `idx_feedback_id` (`feedback_id`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COMMENT='意见反馈截图附件(文件落磁盘, DB存元信息)';

CREATE TABLE `tbl_feedback_reply` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `feedback_id` bigint(20) NOT NULL COMMENT '反馈ID(tbl_feedback.id)',
  `sender_type` varchar(16) NOT NULL COMMENT '发送方: USER用户追评/ADMIN管理员回复/SYSTEM状态轨迹',
  `sender_id` varchar(64) DEFAULT NULL COMMENT '发送方OIDC sub(SYSTEM为操作人)',
  `sender_name` varchar(128) DEFAULT NULL COMMENT '发送方展示名',
  `dsh_content` varchar(1000) NOT NULL COMMENT '消息内容(规避保留字content)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '消息时间',
  PRIMARY KEY (`id`),
  KEY `idx_feedback_time` (`feedback_id`,`create_time`,`id`)
) ENGINE=InnoDB AUTO_INCREMENT=221 DEFAULT CHARSET=utf8mb4 COMMENT='反馈对话流(回复/追评/状态轨迹)';

CREATE TABLE `tbl_model_info` (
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

CREATE TABLE `tbl_oidc_auth_code` (
  `code` varchar(128) NOT NULL,
  `client_id` varchar(64) NOT NULL,
  `sub` varchar(64) NOT NULL,
  `redirect_uri` varchar(512) NOT NULL,
  `scope` varchar(255) DEFAULT NULL,
  `nonce` varchar(255) DEFAULT NULL,
  `code_challenge` varchar(128) NOT NULL,
  `expires_at` bigint(20) NOT NULL COMMENT 'epoch seconds',
  `auth_time` bigint(20) NOT NULL DEFAULT '0' COMMENT '用户实际认证时间',
  `is_used` tinyint(4) NOT NULL DEFAULT '0',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`code`),
  KEY `idx_oidc_code_exp` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='一次性授权码';

CREATE TABLE `tbl_oidc_client` (
  `client_id` varchar(64) NOT NULL,
  `redirect_uris` varchar(1000) NOT NULL COMMENT '逗号分隔，精确匹配；{port} 表示允许任意回环端口',
  `scopes` varchar(255) NOT NULL DEFAULT 'openid profile email',
  `is_pkce_required` tinyint(4) NOT NULL DEFAULT '1',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`client_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='OIDC 客户端注册（public client，强制 PKCE）';

CREATE TABLE `tbl_oidc_login_session` (
  `session_id` char(64) NOT NULL,
  `sub` varchar(64) NOT NULL,
  `auth_time` bigint(20) NOT NULL,
  `expires_at` bigint(20) NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`session_id`),
  KEY `idx_oidc_session_exp` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='IdP 登录会话，支撑多客户端免密 SSO';

CREATE TABLE `tbl_oidc_permission` (
  `permission_code` varchar(64) NOT NULL COMMENT '权限点，如 user:delete',
  `permission_name` varchar(64) NOT NULL COMMENT '权限显示名',
  `description` varchar(255) DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`permission_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RBAC 权限点定义';

CREATE TABLE `tbl_oidc_refresh_token` (
  `token_hash` char(64) NOT NULL COMMENT '令牌明文的 SHA-256，明文不落库',
  `sub` varchar(64) NOT NULL,
  `client_id` varchar(64) NOT NULL,
  `scope` varchar(255) DEFAULT NULL,
  `expires_at` bigint(20) NOT NULL,
  `is_revoked` tinyint(4) NOT NULL DEFAULT '0',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`token_hash`),
  KEY `idx_oidc_refresh_sub` (`sub`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='刷新令牌（轮换制）';

CREATE TABLE `tbl_oidc_role` (
  `role_code` varchar(64) NOT NULL COMMENT '角色编码，如 ADMIN / USER',
  `role_name` varchar(64) NOT NULL COMMENT '角色显示名',
  `description` varchar(255) DEFAULT NULL,
  `is_builtin` tinyint(4) NOT NULL DEFAULT '0' COMMENT '内置角色不允许删除',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RBAC 角色定义';

CREATE TABLE `tbl_oidc_role_permission` (
  `role_code` varchar(64) NOT NULL COMMENT '角色编码',
  `permission_code` varchar(64) NOT NULL COMMENT '权限点',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`role_code`,`permission_code`),
  KEY `idx_oidc_rp_perm` (`permission_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色-权限关联（多对多）';

-- >>> MENU_TREE_BEGIN >>>
-- 以下菜单树段落与 dsh-oidc-sso/src/main/resources/db/schema.sql 同源，
-- 由 extract_menu_sql.py 抽取，请勿手工编辑；改动请改 IdP schema 后重新同步。
-- ===== 菜单树：角色与菜单的关联基准 =====
-- 管控端侧栏按「分组 → 菜单项」两层组织（见前端 MainLayout.vue 的 allGroups）。
-- 这里把同一棵树登记成数据，使「角色 ↔ 菜单」成为可配置关系而不是前端硬编码：
--   menu_code       菜单唯一编码，前端菜单项与路由共用（如 model-manage）
--   parent_code     所属分组编码；空表示分组本身（分组不对应页面，不做权限点）
--   permission_code 该菜单对应的权限点；空表示仅登录即可见（如只读监控页）
-- 树形权限继承规则（与 IdP 的 listPermissionsBySub 一致）：
--   拥有父菜单 ⇒ 可见其全部后代菜单；
--   只拥有子菜单 ⇒ 仅可见该子菜单，看不到同级其他菜单。
-- 因此分组本身不需要独立权限点：绑定分组等价于绑定它下面所有叶子菜单。
CREATE TABLE IF NOT EXISTS `tbl_oidc_menu` (
  `menu_code` varchar(64) NOT NULL COMMENT '菜单编码，如 model-manage',
  `menu_name` varchar(64) NOT NULL COMMENT '菜单显示名',
  `parent_code` varchar(64) DEFAULT NULL COMMENT '所属分组编码；空=分组本身',
  `menu_path` varchar(255) NOT NULL COMMENT '物化路径，如 resource/models；用于一次 LIKE 展开子树',
  `route_path` varchar(128) DEFAULT NULL COMMENT '前端路由路径；分组本身无路由',
  `permission_code` varchar(64) DEFAULT NULL COMMENT '该菜单的权限点；空=登录即可见',
  `icon` varchar(64) NOT NULL DEFAULT '' COMMENT '前端图标组件名；空=前端用默认图标',
  `sort_order` int NOT NULL DEFAULT 0 COMMENT '同级排序',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`menu_code`),
  KEY `idx_oidc_menu_parent` (`parent_code`),
  KEY `idx_oidc_menu_path` (`menu_path`),
  KEY `idx_oidc_menu_route` (`route_path`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='管控端菜单树（角色↔菜单关联基准）';

-- 角色与菜单的多对多关联。一行代表「该角色可见该菜单」。
-- 只存直接授权的菜单，不存继承展开后的结果；继承在计算有效权限时展开，
-- 保证「取消父菜单授权」能立刻收回子菜单的可见性。
CREATE TABLE IF NOT EXISTS `tbl_oidc_role_menu` (
  `role_code` varchar(64) NOT NULL COMMENT '角色编码',
  `menu_code` varchar(64) NOT NULL COMMENT '菜单编码',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`role_code`, `menu_code`),
  KEY `idx_oidc_rm_menu` (`menu_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='角色-菜单关联（多对多）';

-- 菜单所需的权限点：auto_grant=1 随菜单授权自动授予（入口权限），
-- auto_grant=0 是页面内动作权限，需单独做功能授权（只用于提示，不参与菜单可见性）。
CREATE TABLE IF NOT EXISTS `tbl_oidc_menu_permission` (
  `menu_code` varchar(64) NOT NULL COMMENT '菜单编码',
  `permission_code` varchar(64) NOT NULL COMMENT '权限点编码',
  `auto_grant` tinyint(4) NOT NULL DEFAULT 0 COMMENT '1=随菜单授权自动授予；0=需单独功能授权',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`menu_code`, `permission_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='菜单-权限点关联（区分入口权限与功能权限）';

-- 角色与权限是「定义」，用 INSERT IGNORE 幂等补充（新增权限点会被自动登记，
-- 已有行不会被覆盖）。映射数据不在这里写，避免重跑覆盖人工配置。
INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('ADMIN', '管理员', '内置管理员，默认授予全部权限', 1),
('USER', '普通用户', '仅可注册、查看与更新自己的资料', 1),
('RELEASE_TRACK', '发版轨迹', '可查看并维护发版记录与客户端安装包', 1),
('RESOURCE_MANAGER', '资源分发管理员', '可进入模型管理与插件市场管理', 1),
('SYSTEM_CONFIG', '系统配置管理员', '可进入通用配置、限流配置与埋点配置', 1),
('FEEDBACK_MANAGER', '反馈管理员', '可在管控端提交、查看全部反馈并流转处理状态', 1),
('RECIPE_MANAGER', '配方管理员', '可在管控端维护客户端配方广场的配方目录', 1),
('WORKSPACE_MANAGER', '工作台管理员', '可在管控端维护客户端工作台目录（归属 profile、插件白名单、技能集）', 1);

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('user:register', '用户注册', '匿名或已登录用户创建新账号'),
('user:read:self', '查看自己', '读取本人资料'),
('user:update:self', '更新自己', '修改本人资料，不含角色与启停状态'),
('user:list', '查询所有用户', '分页列出全部用户'),
('user:read:any', '查询其他用户', '读取任意指定用户资料'),
('user:update:any', '管理其他用户', '修改任意用户资料、分配角色、启停账号'),
('user:delete', '删除用户', '删除指定用户及其关联数据'),
('role:list', '查看角色', '查看角色列表及角色已分配权限'),
('role:manage', '管理角色', '新增/编辑/删除角色、调整角色权限'),
('permission:list', '查看权限', '查看权限点及其被授予的角色'),
('permission:manage', '管理权限', '维护权限点的显示名与说明'),
('release:record:manage', '管理发版记录', '新增/编辑/发布/下线/删除发版记录；查看不校验'),
('release:package:manage', '管理安装包', '上传/发布/下线/删除客户端安装包；查看与下载不校验'),
('model:manage', '模型管理', '进入模型管理菜单并管理模型配置'),
('plugin:manage', '插件市场管理', '进入插件市场管理菜单并维护插件'),
('general-config:manage', '通用配置', '进入通用配置菜单并修改平台级配置'),
('rate-limit:manage', '限流配置', '进入限流配置菜单并调整限流规则'),
('track-config:manage', '埋点配置', '进入埋点配置菜单并维护埋点规则'),
('feedback:manage', '反馈管理', '管控端提交反馈、查看全部反馈、流转状态；无此权限仅看自己提交的'),
('recipe:manage', '配方市场管理', '进入配方管理菜单并维护客户端配方广场目录'),
('workspace:manage', '工作台管理', '进入工作台管理菜单并维护客户端工作台目录；无此权限客户端仍可拉取上架工作台'),
('centrifugo:monitor', '实时通道监控', '进入实时通道运维页查看节点统计、频道与在线连接（只读）'),
('centrifugo:manage', '实时通道管理', '在实时通道运维页手动发布消息、断开客户端连接（有副作用）');

-- 存量账号的角色兜底不放 SQL：只对「完全没有角色」的账号补 USER，
-- 由 BootstrapRunner.backfillUserRole() 在启动时执行，避免每次重跑把管理员
-- 手工调整过的角色配置覆盖回去。全新账号由注册/创建接口显式授予 USER。

-- ===== 菜单树种子（与管控端前端 MainLayout.vue 的分组/菜单项一一对应）=====
-- menu_path 是物化路径（父路径 + '/' + menu_code），用于「拥有父菜单 ⇒ 可见全部子菜单」
-- 的继承在一次 LIKE 里展开，避免 MySQL 5.7 缺少递归 CTE。
-- permission_code 沿用既有权限点；为空表示该菜单对所有登录用户开放（只读页）。
-- 老库补列：icon 是菜单动态化后新增的字段，用 information_schema 条件式 ALTER 保证幂等。
SET @has_menu_icon = (SELECT COUNT(*) FROM information_schema.COLUMNS
                      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_oidc_menu' AND COLUMN_NAME = 'icon');
SET @menu_icon_ddl = IF(@has_menu_icon = 0,
  'ALTER TABLE `tbl_oidc_menu` ADD COLUMN `icon` varchar(64) NOT NULL DEFAULT '''' AFTER `permission_code`',
  'SELECT 1');
PREPARE stmt FROM @menu_icon_ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `icon`, `sort_order`) VALUES
('monitor', '运行监控', NULL, 'monitor', NULL, NULL, 'Monitor', 10),
('online', '实时在线监控', 'monitor', 'monitor/online', '/online', NULL, 'Monitor', 11),
('centrifugo', '实时通道运维', 'monitor', 'monitor/centrifugo', '/centrifugo', 'centrifugo:monitor', 'Connection', 12),
('version-stats', '版本分布统计', 'monitor', 'monitor/version-stats', '/stats/version', NULL, 'PieChart', 13),
('exceptions', '异常追踪', 'monitor', 'monitor/exceptions', '/exceptions', NULL, 'Warning', 14),
('capability', '能力分析', NULL, 'capability', NULL, NULL, 'DataLine', 20),
('capability-analysis', '插件与技能分析', 'capability', 'capability/capability-analysis', '/capability', NULL, 'DataLine', 21),
('resource', '资源分发', NULL, 'resource', NULL, NULL, 'Box', 30),
('models', '模型管理', 'resource', 'resource/models', '/models', 'model:manage', 'Cpu', 31),
('plugins', '插件市场管理', 'resource', 'resource/plugins', '/plugins', 'plugin:manage', 'Box', 32),
('recipes', '配方管理', 'resource', 'resource/recipes', '/recipes', 'recipe:manage', 'Box', 33),
('workspaces', '工作台管理', 'resource', 'resource/workspaces', '/workspaces', NULL, 'Box', 34),
('releases', '发版轨迹', 'resource', 'resource/releases', '/releases', NULL, 'Promotion', 35),
('operation', '用户运营', NULL, 'operation', NULL, NULL, 'ChatDotRound', 40),
('feedback', '用户反馈', 'operation', 'operation/feedback', '/feedback', NULL, 'ChatDotRound', 41),
('feedback-conversations', '反馈会话', 'operation', 'operation/feedback-conversations', '/feedback/conversations', 'feedback:manage', 'ChatLineRound', 42),
-- 系统管理 = 人、权限、审计与审批；系统配置 = 运行参数。两者分开，避免治理动作混进资源分发。
('system-admin', '系统管理', NULL, 'system-admin', NULL, NULL, 'Management', 45),
('users', '用户与权限', 'system-admin', 'system-admin/users', '/users', NULL, 'UserFilled', 46),
('compat-fixes', '版本修正审核', 'system-admin', 'system-admin/compat-fixes', '/compat-fixes', 'compat:fix:review', 'CircleCheck', 47),
('audit-logs', '审计日志', 'system-admin', 'system-admin/audit-logs', '/audit-logs', 'audit:log:view', 'Tickets', 48),
('system', '系统配置', NULL, 'system', NULL, NULL, 'Setting', 50),
('general-config', '通用配置', 'system', 'system/general-config', '/general-config', 'general-config:manage', 'Setting', 51),
('rate-limit-config', '限流配置', 'system', 'system/rate-limit-config', '/rate-limit-config', 'rate-limit:manage', 'Timer', 52),
('track-config', '埋点配置', 'system', 'system/track-config', '/track-config', 'track-config:manage', 'Aim', 53);

-- 角色与菜单的关联：ADMIN 默认关联全部菜单（管理员默认拥有全部菜单）；
-- 其余内置业务角色只关联自己负责的菜单；USER 不关联任何菜单（关联保持为空）。
INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`)
SELECT 'ADMIN', `menu_code` FROM `tbl_oidc_menu`;

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
('RESOURCE_MANAGER', 'models'),
('RESOURCE_MANAGER', 'plugins'),
('RESOURCE_MANAGER', 'compat-fixes'),
('SYSTEM_CONFIG', 'general-config'),
('SYSTEM_CONFIG', 'rate-limit-config'),
('SYSTEM_CONFIG', 'track-config'),
('FEEDBACK_MANAGER', 'feedback-conversations'),
('RECIPE_MANAGER', 'recipes'),
('WORKSPACE_MANAGER', 'workspaces'),
('RELEASE_TRACK', 'releases'),
('SYSTEM_CONFIG', 'audit-logs');

-- 菜单入口权限随菜单授权自动授予（auto_grant=1），来源是菜单自己声明的 permission_code。
INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`)
SELECT `menu_code`, `permission_code`, 1 FROM `tbl_oidc_menu`
WHERE `permission_code` IS NOT NULL AND `permission_code` <> '';

-- 页面内动作权限（auto_grant=0）：勾了菜单也只是能进页面，这些动作要单独功能授权。
INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`) VALUES
('users', 'user:list', 0),
('users', 'user:read:any', 0),
('users', 'user:update:any', 0),
('users', 'user:delete', 0),
('users', 'role:list', 0),
('users', 'role:manage', 0),
('users', 'permission:list', 0),
('users', 'permission:manage', 0),
('recipes', 'recipe:manage', 0),
('recipes', 'recipe:use', 0),
('workspaces', 'workspace:manage', 0),
('releases', 'release:record:manage', 0),
('releases', 'release:package:manage', 0),
('feedback', 'feedback:manage', 0);

-- 老库图标回填：只补空值，不覆盖后续人工调整。
UPDATE `tbl_oidc_menu` SET `icon` = 'Monitor'       WHERE `menu_code` = 'monitor' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Monitor'       WHERE `menu_code` = 'online' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Connection'    WHERE `menu_code` = 'centrifugo' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'PieChart'      WHERE `menu_code` = 'version-stats' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Warning'       WHERE `menu_code` = 'exceptions' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'DataLine'      WHERE `menu_code` IN ('capability', 'capability-analysis') AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Box'           WHERE `menu_code` IN ('resource', 'plugins', 'recipes', 'workspaces') AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Cpu'           WHERE `menu_code` = 'models' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Promotion'     WHERE `menu_code` = 'releases' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'CircleCheck'   WHERE `menu_code` = 'compat-fixes' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'ChatDotRound'  WHERE `menu_code` IN ('operation', 'feedback') AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'ChatLineRound' WHERE `menu_code` = 'feedback-conversations' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Setting'       WHERE `menu_code` IN ('system', 'general-config') AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Timer'         WHERE `menu_code` = 'rate-limit-config' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Aim'           WHERE `menu_code` = 'track-config' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'UserFilled'    WHERE `menu_code` = 'users' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Tickets'       WHERE `menu_code` = 'audit-logs' AND `icon` = '';
UPDATE `tbl_oidc_menu` SET `icon` = 'Management'    WHERE `menu_code` = 'system-admin' AND `icon` = '';

-- 菜单层级纠正（老库若把审计挂在资源分发或顶级，这里统一收敛到「系统管理」）。
UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'system-admin', `menu_path` = 'system-admin/users'
 WHERE `menu_code` = 'users';
UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'system-admin', `menu_path` = 'system-admin/compat-fixes'
 WHERE `menu_code` = 'compat-fixes';
UPDATE `tbl_oidc_menu`
   SET `parent_code` = 'system-admin', `menu_path` = 'system-admin/audit-logs',
       `permission_code` = 'audit:log:view'
 WHERE `menu_code` = 'audit-logs';

-- ===== 通知公告 / 运行状态（V44）=====
-- 两者都属于「系统管理」下的治理动作：通知公告是管理页（发布/删除/看已读），
-- 运行状态是只读体检页；入口权限随菜单授权自动授予（auto_grant=1）。
INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('notice:manage', '通知公告管理', '发布/删除系统公告，查看通知的已读情况'),
('system:status:view', '运行状态查看', '查看数据库/Redis/Centrifugo/JVM/磁盘等运行状态');

INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `icon`, `sort_order`) VALUES
('notices', '通知公告', 'system-admin', 'system-admin/notices', '/notices', 'notice:manage', 'Bell', 49),
('system-status', '运行状态', 'system-admin', 'system-admin/system-status', '/system-status', 'system:status:view', 'Odometer', 50);

INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`) VALUES
('notices', 'notice:manage', 1),
('system-status', 'system:status:view', 1);

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`) VALUES
('ADMIN', 'notice:manage'),
('ADMIN', 'system:status:view'),
('SYSTEM_CONFIG', 'system:status:view');

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
('ADMIN', 'notices'),
('ADMIN', 'system-status'),
('SYSTEM_CONFIG', 'system-status');

-- ===== 依赖节点维护（V47）=====
-- 节点清单入库后由管控端维护，写接口单独收口；读接口复用 system:status:view。
INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`) VALUES
('system:monitor:manage', '运行状态-依赖节点维护', '维护 MySQL / Redis 节点清单，供运行状态逐节点探测');

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`) VALUES
('ADMIN', 'system:monitor:manage'),
('SYSTEM_CONFIG', 'system:monitor:manage');

-- ===== 本地插件/技能（V54）=====
-- 资源分发下新增「本地插件/技能」菜单与角色绑定。入口权限沿用既有 plugin:manage，
-- 不新增权限点；MENU_LOCAL_CAPABILITIES 是仅挂载该菜单的轻量角色，便于按菜单勾选授权。
INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `icon`, `sort_order`) VALUES
('local-capabilities', '本地插件/技能', 'resource', 'resource/local-capabilities', '/local-capabilities', 'plugin:manage', 'Files', 36);

INSERT IGNORE INTO `tbl_oidc_menu_permission` (`menu_code`, `permission_code`, `auto_grant`) VALUES
('local-capabilities', 'plugin:manage', 0);

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
('ADMIN', 'local-capabilities'),
('RESOURCE_MANAGER', 'local-capabilities');

INSERT IGNORE INTO `tbl_oidc_role` (`role_code`, `role_name`, `description`, `is_builtin`) VALUES
('MENU_LOCAL_CAPABILITIES', '菜单：本地插件/技能', '勾选该菜单即可查看并配置本地能力共享', 0);

INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`) VALUES
('MENU_LOCAL_CAPABILITIES', 'local-capabilities');

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`) VALUES
('MENU_LOCAL_CAPABILITIES', 'plugin:manage');

-- <<< MENU_TREE_END <<<






CREATE TABLE `tbl_oidc_signing_key` (
  `kid` varchar(64) NOT NULL,
  `private_der` text NOT NULL COMMENT 'PKCS8 DER 的 Base64',
  `public_der` text NOT NULL COMMENT 'X509 DER 的 Base64',
  `is_active` tinyint(4) NOT NULL DEFAULT '0',
  `created_at` bigint(20) NOT NULL,
  PRIMARY KEY (`kid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='RS256 签名密钥，按 kid 支持轮换';

CREATE TABLE `tbl_oidc_user` (
  `sub` varchar(64) NOT NULL COMMENT 'OIDC subject，稳定不变的用户标识',
  `username` varchar(64) NOT NULL COMMENT '登录名',
  `password_hash` varchar(255) NOT NULL COMMENT 'pbkdf2$iterations$salt$hash',
  `display_name` varchar(128) DEFAULT NULL COMMENT '真实姓名 / 显示名',
  `email` varchar(128) DEFAULT NULL,
  `is_enabled` tinyint(4) NOT NULL DEFAULT '1',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`sub`),
  UNIQUE KEY `uk_oidc_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='OIDC 用户目录';

CREATE TABLE `tbl_oidc_user_role` (
  `sub` varchar(64) NOT NULL COMMENT '用户 sub',
  `role_code` varchar(64) NOT NULL COMMENT '角色编码',
  `expire_time` datetime DEFAULT NULL COMMENT '角色授权到期时间；NULL=永久，到期后签发令牌与权限/菜单计算按 NOW() 过滤；保留行以便续期与审计',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`sub`,`role_code`),
  KEY `idx_oidc_ur_role` (`role_code`),
  KEY `idx_oidc_ur_expire` (`sub`, `expire_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户-角色关联（多对多）';

CREATE TABLE `tbl_plugin_catalog` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL COMMENT '能力唯一码，如 dsh-wall-notifier（与上报 capCode 对应）',
  `entry_id` varchar(64) DEFAULT '' COMMENT '工作台引用标识：PLUGIN=cordis entry id，SKILL=技能目录名；空=未关联',
  `name` varchar(128) NOT NULL,
  `description` varchar(512) DEFAULT '' COMMENT '一句话简介',
  `cap_type` varchar(16) NOT NULL DEFAULT 'PLUGIN' COMMENT 'PLUGIN / SKILL / RECIPE',
  `version` varchar(32) NOT NULL DEFAULT '1.0.0',
  `author` varchar(64) DEFAULT '' COMMENT '维护者',
  `download_url` varchar(512) DEFAULT '' COMMENT '获取地址（git / npm / 市场详情页）',
  `install_spec` varchar(255) DEFAULT '' COMMENT '可安装的 pnpm 依赖规格（npm 包名 / git+URL#path:子目录 / file:路径）；为空=不可一键安装',
  `install_method` varchar(32) DEFAULT 'market' COMMENT 'market / npm / git / manual',
  `tags` varchar(255) DEFAULT '' COMMENT '逗号分隔标签',
  `cover` varchar(512) DEFAULT '' COMMENT '封面图 URL',
  `access_rule` varchar(4000) NOT NULL DEFAULT '' COMMENT '访问条件JSON；空=不限制',
  `status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1=上架 0=下架',
  `dsh_version_range` varchar(64) NOT NULL DEFAULT '*' COMMENT '要求 dsh 版本区间（空/*=不限制）；V33',
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cap_code` (`cap_code`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COMMENT='插件/技能/Recipe 市场目录（运营可维护，服务端不自动改）';

CREATE TABLE `tbl_plugin_client_usage` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL,
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_mac` varchar(64) NOT NULL DEFAULT '' COMMENT '客户端 MAC（仅展示辅助信息，不参与唯一键）',
  `client_ip` varchar(64) NOT NULL,
  `profile` varchar(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
  `is_used` tinyint(4) NOT NULL DEFAULT '0' COMMENT '当前是否在使用(已装/启用)',
  `is_called` tinyint(4) NOT NULL DEFAULT '0' COMMENT '当前是否在调用',
  `last_active_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_client_cap` (`client_id`,`profile`,`cap_code`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件客户端当前在用/调用快照';

CREATE TABLE `tbl_plugin_info` (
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
  UNIQUE KEY `uk_cap_code` (`cap_code`)
) ENGINE=InnoDB AUTO_INCREMENT=15 DEFAULT CHARSET=utf8mb4 COMMENT='插件原信息（基础信息）';

CREATE TABLE `tbl_plugin_install_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_name` varchar(128) DEFAULT NULL COMMENT '上报时的名称快照（cap_code 未必等于包名）',
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `cap_source` varchar(16) NOT NULL DEFAULT '' COMMENT '来源；LOCAL=本地安装',
  `package_spec` varchar(255) DEFAULT NULL COMMENT '安装时使用的依赖规格（如 @scope/pkg@1.2.3、file:…、git+https://…）',
  `registry_url` varchar(255) DEFAULT NULL COMMENT '实际取包的 npm 仓库根地址（空=未指定仓库，走 profile 默认 .npmrc）',
  `install_duration_ms` int(11) DEFAULT NULL COMMENT '安装耗时（毫秒，客户端实测）',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `profile` varchar(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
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
) ENGINE=InnoDB AUTO_INCREMENT=4097 DEFAULT CHARSET=utf8mb4 COMMENT='插件安装事件日志';

CREATE TABLE `tbl_plugin_invoke_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `cap_source` varchar(16) NOT NULL DEFAULT '' COMMENT '来源；LOCAL=本地安装',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `profile` varchar(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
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
) ENGINE=InnoDB AUTO_INCREMENT=8193 DEFAULT CHARSET=utf8mb4 COMMENT='插件调用事件日志';

CREATE TABLE `tbl_plugin_package` (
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
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COMMENT='插件包本地存储元数据';

CREATE TABLE `tbl_plugin_setting` (
  `setting_key` varchar(64) NOT NULL COMMENT '设置键',
  `setting_value` varchar(512) DEFAULT '' COMMENT '设置值',
  `remark` varchar(255) DEFAULT '' COMMENT '说明',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`setting_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件分发设置（源地址/存储路径）';

CREATE TABLE `tbl_recipe` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `recipe_code` varchar(64) NOT NULL COMMENT '配方唯一码，如 web-workbench',
  `title_zh` varchar(128) NOT NULL COMMENT '中文标题',
  `title_en` varchar(128) NOT NULL COMMENT '英文标题',
  `desc_zh` varchar(512) DEFAULT '' COMMENT '中文描述',
  `desc_en` varchar(512) DEFAULT '' COMMENT '英文描述',
  `suggested_profile` varchar(64) NOT NULL COMMENT '建议的 dsh profile 名（导入时可改）',
  `sort_order` int(11) NOT NULL DEFAULT '0' COMMENT '展示顺序，越小越靠前',
  `status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1=上架 0=下架',
  `dsh_version_range` varchar(64) NOT NULL DEFAULT '*' COMMENT '适用 dsh 版本区间（空/*=不限制）；V33',
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_recipe_code` (`recipe_code`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COMMENT='客户端配方广场目录（管控端维护，客户端只读上架项）';

CREATE TABLE `tbl_recipe_grant` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `recipe_id` bigint(20) NOT NULL COMMENT 'tbl_recipe.id',
  `principal_type` varchar(16) NOT NULL COMMENT '主体类型：ROLE=全局角色编码 / USER=用户 stable sub',
  `principal_id` varchar(128) NOT NULL COMMENT '角色编码或用户 stable sub',
  `permission` varchar(16) NOT NULL COMMENT '权限：MANAGE=可维护（隐含使用） / USE=仅可使用',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_recipe_grant` (`recipe_id`, `principal_type`, `principal_id`, `permission`),
  KEY `idx_recipe_id` (`recipe_id`),
  KEY `idx_principal` (`principal_type`, `principal_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='配方授权：全局角色/用户 × 管理/使用';

CREATE TABLE `tbl_profile_asset` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `owner_type` varchar(16) NOT NULL COMMENT '归属类型：WORKSPACE=工作台 / RECIPE=profile 配方',
  `owner_id` bigint(20) NOT NULL COMMENT '归属 id：tbl_workspace.id 或 tbl_recipe.id',
  `cap_type` varchar(16) NOT NULL DEFAULT '' COMMENT '能力类型：PLUGIN / SKILL；手工输入未命中目录时为空串',
  `cap_code` varchar(128) NOT NULL DEFAULT '' COMMENT '命中的目录能力码；未命中为空串',
  `entry_id` varchar(128) NOT NULL DEFAULT '' COMMENT '命中的引用 id（插件=cordis entry id，技能=技能目录名）；未命中为空串',
  `spec` varchar(512) NOT NULL COMMENT '下发给客户端的原始值：工作台插件=entry id，技能=目录名，配方=pnpm 包规格',
  `source` varchar(16) NOT NULL DEFAULT 'MANUAL' COMMENT '来源：PICKED=从平台目录选中 / MANUAL=手工输入',
  `sort_order` int(11) NOT NULL DEFAULT '0' COMMENT '同一归属内的顺序',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_owner_asset` (`owner_type`, `owner_id`, `cap_type`, `spec`),
  KEY `idx_owner` (`owner_type`, `owner_id`, `sort_order`),
  KEY `idx_cap_code` (`cap_type`, `cap_code`),
  KEY `idx_entry_id` (`cap_type`, `entry_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台/配方的插件与技能引用（一能力一行，替代 *_json 单列）';

CREATE TABLE `tbl_release_note` (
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
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COMMENT='版本发布说明表(设置-版本情况)';

CREATE TABLE `tbl_skill_catalog` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL COMMENT '能力唯一码（技能表内唯一；可与插件表同名）',
  `entry_id` varchar(64) DEFAULT '' COMMENT '工作台引用标识：SKILL=技能目录名',
  `name` varchar(128) NOT NULL,
  `description` varchar(512) DEFAULT '' COMMENT '一句话简介',
  `cap_type` varchar(16) NOT NULL DEFAULT 'SKILL' COMMENT 'SKILL / RECIPE',
  `version` varchar(32) NOT NULL DEFAULT '1.0.0',
  `author` varchar(64) DEFAULT '' COMMENT '维护者',
  `download_url` varchar(512) DEFAULT '' COMMENT '获取地址',
  `install_spec` varchar(255) DEFAULT '' COMMENT '安装规格；技能为空时走包上传',
  `install_method` varchar(32) DEFAULT 'market' COMMENT 'market / git / manual / server',
  `tags` varchar(255) DEFAULT '' COMMENT '逗号分隔标签',
  `cover` varchar(512) DEFAULT '' COMMENT '封面图 URL',
  `access_rule` varchar(4000) NOT NULL DEFAULT '' COMMENT '访问条件JSON；空=不限制',
  `status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1=上架 0=下架',
  `dsh_version_range` varchar(64) NOT NULL DEFAULT '*' COMMENT '要求 dsh 版本区间（空/*=不限制）；V33',
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cap_code` (`cap_code`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COMMENT='技能/配方市场目录（与插件目录分表，允许同名同版本）';

CREATE TABLE `tbl_skill_client_usage` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL,
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_mac` varchar(64) NOT NULL DEFAULT '' COMMENT '客户端 MAC（仅展示辅助信息，不参与唯一键）',
  `client_ip` varchar(64) NOT NULL,
  `profile` varchar(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
  `is_used` tinyint(4) NOT NULL DEFAULT '0' COMMENT '当前是否在使用(已装/启用)',
  `is_called` tinyint(4) NOT NULL DEFAULT '0' COMMENT '当前是否在调用',
  `last_active_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_client_cap` (`client_id`,`profile`,`cap_code`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能客户端当前在用/调用快照';

CREATE TABLE `tbl_skill_info` (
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
  UNIQUE KEY `uk_cap_code` (`cap_code`)
) ENGINE=InnoDB AUTO_INCREMENT=15 DEFAULT CHARSET=utf8mb4 COMMENT='技能原信息（基础信息）';

CREATE TABLE `tbl_skill_install_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_name` varchar(128) DEFAULT NULL COMMENT '上报时的名称快照（cap_code 未必等于包名）',
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `cap_source` varchar(16) NOT NULL DEFAULT '' COMMENT '来源；LOCAL=本地安装',
  `package_spec` varchar(255) DEFAULT NULL COMMENT '安装时使用的依赖规格（技能通常为空，技能是目录拷贝）',
  `registry_url` varchar(255) DEFAULT NULL COMMENT '实际取包的 npm 仓库根地址（技能通常为空）',
  `install_duration_ms` int(11) DEFAULT NULL COMMENT '安装耗时（毫秒，客户端实测）',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `profile` varchar(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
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
) ENGINE=InnoDB AUTO_INCREMENT=4097 DEFAULT CHARSET=utf8mb4 COMMENT='技能安装事件日志';

CREATE TABLE `tbl_skill_invoke_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `message_id` varchar(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）',
  `cap_code` varchar(64) NOT NULL,
  `cap_version` varchar(32) DEFAULT NULL COMMENT '上报时的版本快照',
  `cap_source` varchar(16) NOT NULL DEFAULT '' COMMENT '来源；LOCAL=本地安装',
  `tenant_id` varchar(64) DEFAULT '' COMMENT '租户ID',
  `user_id` varchar(64) DEFAULT NULL,
  `user_name` varchar(128) DEFAULT NULL,
  `client_id` varchar(128) NOT NULL,
  `client_ip` varchar(64) NOT NULL,
  `profile` varchar(64) NOT NULL DEFAULT '' COMMENT 'dsh 环境（Profile 名，如 web；空=未指定）',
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
) ENGINE=InnoDB AUTO_INCREMENT=8193 DEFAULT CHARSET=utf8mb4 COMMENT='技能调用事件日志';

CREATE TABLE `tbl_skill_package` (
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
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COMMENT='技能包本地存储元数据（与插件包分表）';

CREATE TABLE `tbl_track_config` (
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
) ENGINE=InnoDB AUTO_INCREMENT=13 DEFAULT CHARSET=utf8mb4 COMMENT='埋点配置元数据（事件开关/采样率/维度白名单）';

CREATE TABLE `tbl_track_consumer_offset` (
  `consumer_name` varchar(64) NOT NULL COMMENT '消费任务名，主键',
  `last_read_id` bigint(20) NOT NULL DEFAULT '0' COMMENT '已消费到的 tbl_track_events.id',
  `last_run_time` datetime DEFAULT NULL COMMENT '上次消费时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`consumer_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='埋点消费位点（断点续消费）';

CREATE TABLE `tbl_track_events` (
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
  KEY `idx_create_time` (`create_time`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=130 DEFAULT CHARSET=utf8mb4 COMMENT='原始埋点明细（保留 90 天，禁止看板直接聚合查询）';

CREATE TABLE `tbl_workspace` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `workspace_code` varchar(64) NOT NULL COMMENT '工作台唯一码，如 wall-voice-review',
  `profile_code` varchar(64) NOT NULL COMMENT '归属的 dsh profile 名，工作台共享其 node_modules',
  `title_zh` varchar(128) NOT NULL COMMENT '中文标题',
  `title_en` varchar(128) NOT NULL COMMENT '英文标题',
  `desc_zh` varchar(512) DEFAULT '' COMMENT '中文描述',
  `desc_en` varchar(512) DEFAULT '' COMMENT '英文描述',
  `icon_base64` text NOT NULL COMMENT '64x64 PNG base64；空=无图标',
  `sort_order` int(11) NOT NULL DEFAULT '0' COMMENT '展示顺序，越小越靠前',
  `status` tinyint(4) NOT NULL DEFAULT '1' COMMENT '1=上架 0=下架',
  `dsh_version_range` varchar(64) NOT NULL DEFAULT '*' COMMENT '适用 dsh 版本区间（空/*=不限制）；V33',
  `create_time` datetime NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_workspace_code` (`workspace_code`),
  KEY `idx_profile_code` (`profile_code`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COMMENT='客户端工作台目录（管控端维护，客户端只读上架项）';

CREATE TABLE `tbl_workspace_grant` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `workspace_id` bigint(20) NOT NULL COMMENT '工作台 id',
  `principal_type` varchar(16) NOT NULL COMMENT '主体类型：ROLE=角色编码 / USER=用户 stable sub',
  `principal_id` varchar(128) NOT NULL COMMENT '角色编码或用户 stable sub',
  `permission` varchar(16) NOT NULL COMMENT '权限：MANAGE=可管理（隐含使用） / USE=仅可使用',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_grant` (`workspace_id`, `principal_type`, `principal_id`, `permission`),
  KEY `idx_lookup` (`principal_type`, `principal_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台授权：角色/用户 × 管理/使用';

CREATE TABLE `tbl_local_capability` (
  `id`              bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `cap_uid`         varchar(64)  NOT NULL COMMENT '对外标识（下载/共享引用，UUID）',
  `owner_sub`       varchar(128) NOT NULL COMMENT '上传者 OIDC sub',
  `owner_name`      varchar(128) NOT NULL DEFAULT '' COMMENT '上传者展示名',
  `owner_client_id` varchar(128) NOT NULL DEFAULT '' COMMENT '上传来源客户端标识',
  `cap_type`        varchar(16)  NOT NULL COMMENT 'PLUGIN / SKILL',
  `cap_name`        varchar(128) NOT NULL COMMENT '包名 / 技能名（去重键）',
  `cap_version`     varchar(64)  NOT NULL DEFAULT '0.0.0' COMMENT '版本',
  `description`     varchar(512) NOT NULL DEFAULT '' COMMENT '简介',
  `file_name`       varchar(255) NOT NULL DEFAULT '' COMMENT '原始文件名',
  `storage_path`    varchar(512) NOT NULL DEFAULT '' COMMENT '管控端落盘路径',
  `size_bytes`      bigint(20)   NOT NULL DEFAULT 0 COMMENT '字节数',
  `checksum`        varchar(128) NOT NULL DEFAULT '' COMMENT 'SHA-256',
  `share_scope`     varchar(16)  NOT NULL DEFAULT 'PRIVATE' COMMENT 'PRIVATE / SHARED',
  `create_time`     datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`     datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_local_cap_uid` (`cap_uid`),
  UNIQUE KEY `uk_owner_type_name` (`owner_sub`, `cap_type`, `cap_name`),
  KEY `idx_local_owner` (`owner_sub`),
  KEY `idx_local_name` (`cap_type`, `cap_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端本地插件/技能（上传到管控端后的登记）';

CREATE TABLE `tbl_local_capability_share` (
  `id`            bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `local_id`      bigint(20)   NOT NULL COMMENT 'tbl_local_capability.id',
  `subject_type`  varchar(16)  NOT NULL COMMENT 'CLIENT / USER / GROUP / ROLE',
  `subject_value` varchar(128) NOT NULL COMMENT 'clientId / 用户 sub或用户名 / 组编码 / 角色编码',
  `target_type`   varchar(16)  NOT NULL COMMENT 'PROFILE / WORKSPACE',
  `target_code`   varchar(64)  NOT NULL COMMENT 'profile 名 / 工作台码',
  `create_time`   datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_local_share` (`local_id`, `subject_type`, `subject_value`, `target_type`, `target_code`),
  KEY `idx_share_subject` (`subject_type`, `subject_value`),
  KEY `idx_share_target` (`target_type`, `target_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='本地插件/技能共享目标';

-- ---------------------------------------------------------------------
-- 版本修正工单（V35/V37）：上报工单 + 状态流转轨迹 + 上报设备明细
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_compat_fix_request` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `fingerprint` char(64) NOT NULL COMMENT 'SHA-256(targetType|targetCode|runtime|issues)：同机同问题只开一张工单',
  `status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/APPLIED/APPLY_FAILED/REJECTED/WITHDRAWN/EXPIRED',
  `target_type` varchar(16) NOT NULL COMMENT 'RECIPE / WORKSPACE',
  `target_code` varchar(64) NOT NULL COMMENT '配方码或工作台码（用码而非 id，跨环境导入后 id 会变）',
  `profile_code` varchar(64) NOT NULL DEFAULT '' COMMENT '客户端导入时使用的 profile 名',
  `client_id` varchar(64) NOT NULL DEFAULT '' COMMENT '客户端标识（硬件 MAC）',
  `client_user` varchar(128) NOT NULL DEFAULT '' COMMENT '上报客户端用户',
  `runtime_version` varchar(32) NOT NULL COMMENT '客户端实际 dsh 运行时版本',
  `detected_issues` varchar(4000) NOT NULL DEFAULT '' COMMENT '冲突明细 JSON：[{spec,requiredRange,targetRange,errorMessage}]',
  `proposal` varchar(4000) NOT NULL DEFAULT '' COMMENT '建议改法 JSON：{assetPatches:[{fromSpec,toSpec}],targetRange,note}',
  `applied_summary` varchar(2000) NOT NULL DEFAULT '' COMMENT '生效后的变更摘要',
  `report_count` int(11) NOT NULL DEFAULT '1' COMMENT '同一指纹上报次数',
  `affected_clients` int(11) NOT NULL DEFAULT '1' COMMENT '受影响设备数（distinct clientId，多客户端自动合并后累加）',
  `reviewer_sub` varchar(128) DEFAULT NULL COMMENT '审核人 stable sub',
  `reviewer_name` varchar(128) DEFAULT NULL COMMENT '审核人展示名',
  `review_comment` varchar(512) DEFAULT NULL COMMENT '审核意见',
  `review_time` datetime DEFAULT NULL COMMENT '审核时间',
  `apply_time` datetime DEFAULT NULL COMMENT '生效时间',
  `expire_time` datetime NOT NULL COMMENT '待审超时时间（默认 7 天），过期自动 EXPIRED',
  `last_report_time` datetime DEFAULT NULL COMMENT '最后上报时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fingerprint` (`fingerprint`),
  KEY `idx_status_time` (`status`, `create_time`),
  KEY `idx_client` (`client_id`),
  KEY `idx_target` (`target_type`, `target_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户端上报的版本修正工单（需管理员审核后生效）';

CREATE TABLE IF NOT EXISTS `tbl_compat_fix_event` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `request_id` bigint(20) NOT NULL COMMENT '工单 id',
  `from_status` varchar(16) DEFAULT NULL COMMENT '流转前状态；首次创建为空',
  `to_status` varchar(16) NOT NULL COMMENT '流转后状态',
  `actor_type` varchar(16) NOT NULL COMMENT 'CLIENT / ADMIN / SYSTEM',
  `actor_id` varchar(128) NOT NULL DEFAULT '' COMMENT '管理员 sub 或客户端标识',
  `actor_name` varchar(128) NOT NULL DEFAULT '' COMMENT '展示名',
  `comment` varchar(512) NOT NULL DEFAULT '' COMMENT '说明',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_request` (`request_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本修正工单状态流转轨迹（只追加）';

CREATE TABLE IF NOT EXISTS `tbl_compat_fix_reporter` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `request_id` bigint(20) NOT NULL COMMENT '所属工单 id',
  `client_id` varchar(64) NOT NULL COMMENT '设备标识（硬件 MAC）；缺失统一记 unknown',
  `client_user` varchar(128) NOT NULL DEFAULT '' COMMENT '上报时的登录用户',
  `profile_code` varchar(64) NOT NULL DEFAULT '' COMMENT '上报时的 dsh profile',
  `report_count` int(11) NOT NULL DEFAULT '1' COMMENT '该设备上报次数',
  `first_report_time` datetime DEFAULT NULL COMMENT '首次上报时间',
  `last_report_time` datetime DEFAULT NULL COMMENT '最近上报时间',
  `last_error` varchar(512) NOT NULL DEFAULT '' COMMENT '最近一次报错片段（各机器现场不同，分开留存）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_request_client` (`request_id`, `client_id`),
  KEY `idx_client` (`client_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='版本修正工单的上报设备明细（同一工单可多台）';

-- ---------------------------------------------------------------------
-- 管理端变更操作审计（V38）：只追加，不修改、不删除
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_audit_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `trace_id` varchar(64) NOT NULL DEFAULT '' COMMENT '请求链路 id（留作扩展）',
  `module` varchar(64) NOT NULL DEFAULT '' COMMENT '模块标识：plugin/recipe/workspace/user/...',
  `module_label` varchar(64) NOT NULL DEFAULT '' COMMENT '模块中文名',
  `action` varchar(24) NOT NULL DEFAULT '' COMMENT 'CREATE/UPDATE/DELETE/PUBLISH/UNPUBLISH/UPLOAD/REVIEW/APPLY/OPERATE',
  `action_label` varchar(32) NOT NULL DEFAULT '' COMMENT '动作中文名',
  `target_type` varchar(32) NOT NULL DEFAULT '' COMMENT '目标类型',
  `target_id` varchar(128) NOT NULL DEFAULT '' COMMENT '目标 id/编码（取路径末段）',
  `target_hint` varchar(200) NOT NULL DEFAULT '' COMMENT '目标摘要（请求路径）',
  `operator_sub` varchar(128) NOT NULL DEFAULT '' COMMENT '操作人 OIDC sub',
  `operator_name` varchar(128) NOT NULL DEFAULT '' COMMENT '操作人展示名',
  `actor_type` varchar(16) NOT NULL DEFAULT '' COMMENT 'ADMIN/CLIENT/ANONYMOUS/SYSTEM',
  `client_ip` varchar(64) NOT NULL DEFAULT '' COMMENT '来源 IP',
  `user_agent` varchar(256) NOT NULL DEFAULT '' COMMENT 'UA',
  `request_method` varchar(16) NOT NULL DEFAULT '' COMMENT 'HTTP 方法',
  `request_uri` varchar(300) NOT NULL DEFAULT '' COMMENT '请求路径',
  `request_body` varchar(2000) NOT NULL DEFAULT '' COMMENT '请求体（脱敏截断）',
  `query_string` varchar(500) NOT NULL DEFAULT '' COMMENT '查询串（脱敏截断）',
  `result` varchar(16) NOT NULL DEFAULT '' COMMENT 'SUCCESS/FAIL',
  `http_status` int(11) DEFAULT NULL COMMENT 'HTTP 状态',
  `error_message` varchar(500) DEFAULT NULL COMMENT '失败原因（业务码 message 或异常）',
  `duration_ms` bigint(20) DEFAULT NULL COMMENT '耗时毫秒',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
  PRIMARY KEY (`id`),
  KEY `idx_time` (`create_time`),
  KEY `idx_module_time` (`module`, `create_time`),
  KEY `idx_operator` (`operator_sub`),
  KEY `idx_result` (`result`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='管理端变更操作审计日志（只追加）';

-- ---------------------------------------------------------------------
-- 通知中心（V43/V49）：公告/定向通知 + 已读状态
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_notice` (
  `id`             bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title`          varchar(200) NOT NULL DEFAULT '' COMMENT '标题',
  `content`        varchar(2000) NOT NULL DEFAULT '' COMMENT '正文（纯文本）',
  `category`       varchar(32)  NOT NULL DEFAULT 'SYSTEM' COMMENT 'SYSTEM/COMPAT/PERMISSION/ACCOUNT/FEEDBACK/RELEASE',
  `level`          varchar(16)  NOT NULL DEFAULT 'INFO' COMMENT 'INFO/SUCCESS/WARN/ERROR',
  `target_type`    varchar(16)  NOT NULL DEFAULT 'ALL' COMMENT 'ALL/USER/CLIENT/GROUP',
  `target_key`     varchar(128) NOT NULL DEFAULT '' COMMENT 'USER 时为 OIDC sub；CLIENT 时为 clientId；GROUP 时为分组编码',
  `push_user_count`   int(11)   NOT NULL DEFAULT 0 COMMENT 'V50：发布时目标账号数',
  `push_client_count` int(11)   NOT NULL DEFAULT 0 COMMENT 'V50：发布时目标设备数',
  `link_path`      varchar(200) NOT NULL DEFAULT '' COMMENT '管控端跳转路径',
  `client_action`  varchar(32)  NOT NULL DEFAULT 'NONE' COMMENT '客户端联动：NONE/REFRESH_CATALOG/RETRY_INSTALL/REOPEN_APP',
  `biz_type`       varchar(32)  NOT NULL DEFAULT '' COMMENT '业务类型（COMPAT_FIX/FEEDBACK/USER/NOTICE）',
  `biz_id`         varchar(64)  NOT NULL DEFAULT '' COMMENT '业务主键',
  `publisher_sub`  varchar(128) NOT NULL DEFAULT '' COMMENT '发布人 sub',
  `publisher_name` varchar(128) NOT NULL DEFAULT '' COMMENT '发布人展示名',
  `create_time`    datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `expire_time`    datetime     DEFAULT NULL COMMENT '过期时间（NULL 不过期）',
  PRIMARY KEY (`id`),
  KEY `idx_target` (`target_type`, `target_key`, `id`),
  KEY `idx_time` (`create_time`),
  KEY `idx_biz` (`biz_type`, `biz_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '站内通知（公告/定向通知）';

CREATE TABLE IF NOT EXISTS `tbl_notice_read` (
  `notice_id`   bigint(20)   NOT NULL COMMENT '通知 id',
  `reader`      varchar(128) NOT NULL COMMENT '读者标识：OIDC sub 或 clientId',
  `reader_type` varchar(16)  NOT NULL DEFAULT 'CONSOLE' COMMENT 'V49：CONSOLE 管控端账号 / CLIENT 桌面客户端',
  `read_time`   datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '已读时间',
  PRIMARY KEY (`notice_id`, `reader`),
  KEY `idx_reader` (`reader`, `notice_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '通知已读状态';

-- ---------------------------------------------------------------------
-- 多实例运行状态（V46）与依赖节点清单（V47）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tbl_instance_status` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT,
    `instance_id`    VARCHAR(160) NOT NULL COMMENT '实例标识：主机名:端口',
    `service_name`   VARCHAR(120) NOT NULL DEFAULT 'dsh-manager-backend' COMMENT '服务名（V48），用于按服务分组',
    `hostname`       VARCHAR(160) NOT NULL DEFAULT '' COMMENT '主机名',
    `ip`             VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '本机 IP',
    `port`           INT          NOT NULL DEFAULT 0 COMMENT '实际监听端口',
    `version`        VARCHAR(64)  NOT NULL DEFAULT 'dev' COMMENT '应用版本',
    `start_time`     DATETIME     NULL COMMENT '进程启动时间',
    `heartbeat_time` DATETIME     NOT NULL COMMENT '最近心跳时间，超 60s 视为离线',
    `snapshot_json`  MEDIUMTEXT   NULL COMMENT '最近一次体检快照',
    `create_time`    DATETIME     NOT NULL COMMENT '首次注册时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_instance` (`instance_id`),
    KEY `idx_heartbeat` (`heartbeat_time`),
    KEY `idx_service` (`service_name`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='后端实例心跳与运行快照';

CREATE TABLE IF NOT EXISTS `tbl_monitor_node` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT,
    `node_type`   VARCHAR(16)  NOT NULL COMMENT 'MYSQL / REDIS',
    `host`        VARCHAR(160) NOT NULL COMMENT '主机名或 IP',
    `port`        INT          NOT NULL COMMENT '端口',
    `label`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '备注，如 主库 / 只读副本 / node-1',
    `enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '1 参与探测，0 暂停',
    `sort_order`  INT          NOT NULL DEFAULT 0,
    `create_time` DATETIME     NOT NULL,
    `update_time` DATETIME     NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_node` (`node_type`, `host`, `port`),
    KEY `idx_type_enabled` (`node_type`, `enabled`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='运行状态-依赖节点清单';

-- ---------------------------------------------------------------------
-- 种子数据：启动期 GeneralSettingService / RateLimitSettingCache 会读这两张表，
-- 缺失时虽能降级启动，但补齐可让集成测试覆盖到配置同步与限流兜底链路。
-- ---------------------------------------------------------------------
INSERT INTO `tbl_api_rate_limit_setting` (`id`, `dsh_fallback`, `dsh_node_count`)
VALUES (1, 'REJECT', 1)
ON DUPLICATE KEY UPDATE `dsh_fallback` = VALUES(`dsh_fallback`), `dsh_node_count` = VALUES(`dsh_node_count`);

INSERT INTO `tbl_dict_version` (`id`, `version`) VALUES (1, 0)
ON DUPLICATE KEY UPDATE `id` = `id`;

