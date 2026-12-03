-- V37：版本修正工单支持「多客户端自动合并」。
--
-- 1) 新增 tbl_compat_fix_reporter：每台设备一行，记录上报次数与最近现场；
--    工单仍是一张（按语义指纹合并），列表页用 affected_clients 冗余展示影响面。
-- 2) tbl_compat_fix_request 增加 affected_clients。
-- 3) 回填：历史工单按自身 client_id 生成一条 reporter，避免新页面显示 0 台。
--
-- 幂等：建表 IF NOT EXISTS；加列前查 information_schema；回填用 INSERT IGNORE。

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

SET @add_col = (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `tbl_compat_fix_request` ADD COLUMN `affected_clients` int(11) NOT NULL DEFAULT 1 COMMENT ''受影响设备数（distinct clientId）'' AFTER `report_count`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'tbl_compat_fix_request'
    AND COLUMN_NAME = 'affected_clients'
);
PREPARE stmt FROM @add_col;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 历史工单回填设备明细（每张单先按自己的 client_id 记一条）。
INSERT IGNORE INTO `tbl_compat_fix_reporter`
  (`request_id`, `client_id`, `client_user`, `profile_code`, `report_count`,
   `first_report_time`, `last_report_time`, `last_error`, `create_time`, `update_time`)
SELECT r.`id`,
       IF(r.`client_id` = '', 'unknown', r.`client_id`),
       IFNULL(r.`client_user`, ''),
       IFNULL(r.`profile_code`, ''),
       IFNULL(r.`report_count`, 1),
       IFNULL(r.`create_time`, NOW()),
       IFNULL(r.`last_report_time`, NOW()),
       '',
       NOW(),
       NOW()
FROM `tbl_compat_fix_request` r;

UPDATE `tbl_compat_fix_request` SET `affected_clients` = 1
WHERE `affected_clients` IS NULL OR `affected_clients` < 1;
