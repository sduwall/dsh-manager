-- V53：客户端本地安装的插件/技能（LOCAL）与共享关系。
--
-- 背景：客户端支持用户从本机安装「非管控端目录」的插件与技能。这类能力：
--   1. 默认私有，仅安装者本机可用；
--   2. 可选择性上传安装包到管控端（客户端有开关），由管理员配置共享给
--      某客户端 / 用户 / 用户组 / 角色，并指定共享到 profile 还是工作台；
--   3. 被共享方从管控端下载后本地安装，埋点类型仍是「本地」。
--
-- 去重口径：同一上传者、同一类型、同一名字只允许一条（uk_owner_type_name）。
-- 客户端安装前还要按目标 profile / 工作台做一次同名校验，冲突直接报错。
--
-- 幂等：CREATE TABLE IF NOT EXISTS + information_schema 条件加列，可重复执行。

CREATE TABLE IF NOT EXISTS `tbl_local_capability` (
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
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '客户端本地插件/技能（上传到管控端后的登记）';

CREATE TABLE IF NOT EXISTS `tbl_local_capability_share` (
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
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '本地插件/技能共享目标';

-- 事件日志补 cap_source：LOCAL 表示本地上传/本地安装来源，'' 表示管控端目录来源。
-- 分析侧据此区分「本地」埋点，表归属仍按插件/技能拆分（LOCAL_SKILL 落技能表）。
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_install_log' AND COLUMN_NAME = 'cap_source'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_install_log` ADD COLUMN `cap_source` varchar(16) NOT NULL DEFAULT '''' COMMENT ''来源；LOCAL=本地安装'' AFTER `cap_version`'
);
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_install_log' AND COLUMN_NAME = 'cap_source'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_install_log` ADD COLUMN `cap_source` varchar(16) NOT NULL DEFAULT '''' COMMENT ''来源；LOCAL=本地安装'' AFTER `cap_version`'
);
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_invoke_log' AND COLUMN_NAME = 'cap_source'),
  'SELECT 1',
  'ALTER TABLE `tbl_plugin_invoke_log` ADD COLUMN `cap_source` varchar(16) NOT NULL DEFAULT '''' COMMENT ''来源；LOCAL=本地安装'' AFTER `cap_version`'
);
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;

SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_invoke_log' AND COLUMN_NAME = 'cap_source'),
  'SELECT 1',
  'ALTER TABLE `tbl_skill_invoke_log` ADD COLUMN `cap_source` varchar(16) NOT NULL DEFAULT '''' COMMENT ''来源；LOCAL=本地安装'' AFTER `cap_version`'
);
PREPARE s FROM @ddl; EXECUTE s; DEALLOCATE PREPARE s;
