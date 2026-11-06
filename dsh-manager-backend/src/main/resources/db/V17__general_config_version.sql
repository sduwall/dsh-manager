-- C5 通用配置规模化：外置版本号 + 行级变更历史
-- tbl_dict 保持既有 11 列设计，一列不改一列不加，版本号与历史单独建表。
--
-- tbl_dict_version : 单行表（id=1），全局单调递增版本号。写配置时在同一事务内 +1，
--   节点靠它 O(1) 判断自己是否落后，避免每 2 分钟全表重载。
-- tbl_dict_his : 每次保存，每个真正发生变化的行写一条历史（旧值/新值/操作/操作人/时间/版本号）。
--   一表三用：① 完整变更历史查询；② 各节点增量同步的变更清单（WHERE version > 上次版本）；
--   ③ 按版本回滚的依据（取该版本各行的 old_value 写回，回滚本身再追加 ROLLBACK 记录）。
-- 说明：原计划另建 tbl_dict_change_log 只记变更 key，现合并进 tbl_dict_his，少一张表且信息更完整。
--
-- 幂等：CREATE TABLE IF NOT EXISTS + INSERT IGNORE（版本行有主键，重跑绝不重置版本号）。
-- 两张表均为全新表，CREATE TABLE 直接声明全部索引，无需 information_schema 条件式 ADD INDEX。
-- verify profile 每次启动重跑本脚本，严禁 ON DUPLICATE KEY UPDATE。
-- MySQL 5.7 兼容：无 ADD INDEX IF NOT EXISTS / CHECK / 窗口函数 / JSON 默认值。
--
-- 【索引设计】
--   tbl_dict_his.idx_his_version : (version, id) —— 节点增量同步按 version 拉流水，
--       InnoDB 二级索引以主键收尾天然有序，无 filesort，长期积累历史后仍只扫增量段。
--   tbl_dict_his.idx_his_code    : (dict_type_code, id) —— 查某个配置项的全部变更历史。
--   tbl_dict_his.idx_his_time    : (create_time) —— 按时间范围查询与历史清理。
--   old_value / new_value / upt_* 从不作为查询条件，不建索引。
--
-- 执行方式：dev / prod 手工执行 external_docs/sql/tbl_dict_version.sql 与 tbl_dict_his.sql，
--   或一次性执行本脚本；verify profile 由 spring.sql.init.schema-locations 自动执行。

CREATE TABLE IF NOT EXISTS `tbl_dict_version` (
  `id` bigint(20) NOT NULL COMMENT '固定为 1',
  `version` bigint(20) NOT NULL DEFAULT '0' COMMENT '全局单调递增版本号',
  `update_time` datetime DEFAULT NULL COMMENT '最后自增时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通用配置全局版本号（单行）';

INSERT IGNORE INTO `tbl_dict_version` (`id`,`version`,`update_time`) VALUES (1, 0, NOW());

-- ===== tbl_dict_his =====

CREATE TABLE IF NOT EXISTS `tbl_dict_his` (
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通用配置行级变更历史（含旧值新值）';
