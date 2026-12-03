-- V38：全量变更操作审计。
--
-- 背景：插件/技能/配方/工作台/模型/发版/用户/角色/菜单/通用配置等所有管理端
-- 新增、修改、删除、上下架、上传操作此前没有统一留痕；出问题只能翻应用日志。
-- 现在由 AuditFilter 统一拦截所有非 GET /api 请求自动落审计（客户端高频上报已排除），
-- 本表只追加、不修改、不删除。
--
-- 幂等：CREATE TABLE IF NOT EXISTS + INSERT IGNORE。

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

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`)
VALUES ('audit:log:view', '审计日志查看', '查看插件/技能/配方/工作台/用户/配置等所有变更操作记录');

-- 管理员与系统配置管理员默认可见；其它角色如需查看可在角色管理页单独授权。
INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
SELECT r.`role_code`, 'audit:log:view' FROM `tbl_oidc_role` r
WHERE r.`role_code` IN ('ADMIN', 'SYSTEM_CONFIG');

INSERT IGNORE INTO `tbl_oidc_menu`
  (`menu_code`, `menu_name`, `parent_code`, `menu_path`, `route_path`, `permission_code`, `sort_order`)
VALUES ('audit-logs', '审计日志', 'resource', 'resource/audit-logs', '/audit-logs', 'audit:log:view', 37);

-- 只建菜单不够：侧边栏按「角色-菜单」渲染，没挂到角色就等于没入口。
INSERT IGNORE INTO `tbl_oidc_role_menu` (`role_code`, `menu_code`)
SELECT r.`role_code`, 'audit-logs' FROM `tbl_oidc_role` r
WHERE r.`role_code` IN ('ADMIN', 'SYSTEM_CONFIG');

