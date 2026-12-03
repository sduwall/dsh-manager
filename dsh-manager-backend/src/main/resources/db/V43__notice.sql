-- V43：通知中心（系统公告 + 个人/客户端定向通知 + 已读状态）。
--
-- 背景：工单审批结果、账号停用、菜单授权变更、反馈回复、发版公告此前只能靠人喊，
-- 当事人（管控端用户 / 桌面客户端）完全不知道。这里提供一张统一的通知表：
--   target_type = ALL    所有人可见（公告）
--   target_type = USER   OIDC sub 维度（管控端个人）
--   target_type = CLIENT 客户端 clientId 维度（桌面端，无需账号）
-- 已读状态单独一张表，按 (notice_id, reader) 唯一，reader 是 sub 或 clientId。
--
-- client_action 给桌面端用：REFRESH_CATALOG（重拉目录）/ RETRY_INSTALL（重试安装）
-- / REOPEN_APP（重启生效）/ NONE。管控端不读该字段。
--
-- 幂等：CREATE TABLE IF NOT EXISTS。

CREATE TABLE IF NOT EXISTS `tbl_notice` (
  `id`             bigint(20)   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title`          varchar(200) NOT NULL DEFAULT '' COMMENT '标题',
  `content`        varchar(2000) NOT NULL DEFAULT '' COMMENT '正文（纯文本）',
  `category`       varchar(32)  NOT NULL DEFAULT 'SYSTEM' COMMENT 'SYSTEM/COMPAT/PERMISSION/ACCOUNT/FEEDBACK/RELEASE',
  `level`          varchar(16)  NOT NULL DEFAULT 'INFO' COMMENT 'INFO/SUCCESS/WARN/ERROR',
  `target_type`    varchar(16)  NOT NULL DEFAULT 'ALL' COMMENT 'ALL/USER/CLIENT',
  `target_key`     varchar(128) NOT NULL DEFAULT '' COMMENT 'target_type=USER 时为 OIDC sub；CLIENT 时为 clientId',
  `link_path`      varchar(200) NOT NULL DEFAULT '' COMMENT '管控端跳转路径',
  `client_action`  varchar(32)  NOT NULL DEFAULT 'NONE' COMMENT '客户端联动动作：NONE/REFRESH_CATALOG/RETRY_INSTALL/REOPEN_APP',
  `biz_type`       varchar(32)  NOT NULL DEFAULT '' COMMENT '业务类型（COMPAT_FIX/FEEDBACK/USER/NOTICE）',
  `biz_id`         varchar(64)  NOT NULL DEFAULT '' COMMENT '业务主键，便于追溯与去重',
  `publisher_sub`  varchar(128) NOT NULL DEFAULT '' COMMENT '发布人 sub（系统生成留空）',
  `publisher_name` varchar(128) NOT NULL DEFAULT '' COMMENT '发布人展示名',
  `create_time`    datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `expire_time`    datetime     DEFAULT NULL COMMENT '过期时间（NULL 表示不过期）',
  PRIMARY KEY (`id`),
  KEY `idx_target` (`target_type`, `target_key`, `id`),
  KEY `idx_time` (`create_time`),
  KEY `idx_biz` (`biz_type`, `biz_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '站内通知（公告/定向通知）';

CREATE TABLE IF NOT EXISTS `tbl_notice_read` (
  `notice_id` bigint(20)   NOT NULL COMMENT '通知 id',
  `reader`    varchar(128) NOT NULL COMMENT '读者标识：OIDC sub 或 clientId',
  `read_time` datetime     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '已读时间',
  PRIMARY KEY (`notice_id`, `reader`),
  KEY `idx_reader` (`reader`, `notice_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '通知已读状态';
