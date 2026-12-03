-- V35：客户端上报的「版本修正工单」——上报归客户端，生效归管理员审核。
--
-- 背景：管控端配错版本时，客户端只有 install 才被 dsh 拒绝
--       （installation rejected: incompatible with dsh x.y.z）。此时客户端上报本工单，
--       管控端据此生成建议改法，但必须管理员批准才真正改数据：
--       公共目录是全体客户端共用的，不能让任意终端的运行时版本回写配置。
--
-- 状态机（service/compat/CompatFixStatus）：
--   PENDING → APPROVED → APPLIED ｜ APPROVED → APPLY_FAILED →(retry)→ APPLIED
--   PENDING → REJECTED / WITHDRAWN / EXPIRED
-- 每次流转写 tbl_compat_fix_event，形成可审计轨迹。
--
-- 【幂等性】全部 CREATE 带 IF NOT EXISTS，权限点用 INSERT IGNORE，可重复执行。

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

-- 权限点：版本修正工单审核（与表里一致，未授权者看不到、批不了）。
INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`)
VALUES ('compat:fix:review', '版本修正审核', '审核客户端上报的 dsh 版本不兼容工单；批准后才会改写配方/工作台配置');

-- 管理员与资源分发管理员默认具备该审核权（后续可在角色管理页自行调整）。
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT r.`role_code`, 'compat:fix:review' FROM `tbl_oidc_role` r
WHERE r.`role_code` IN ('ADMIN', 'RESOURCE_MANAGER');

-- 菜单项：资源分发分组下的「版本修正审核」。
INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `sort_order`)
VALUES ('compat-fixes', '版本修正审核', 'resource', 'resource/compat-fixes', '/compat-fixes', 'compat:fix:review', 36);

