-- 通用配置行级变更历史表 tbl_dict_his（单表脚本）
-- 与 resources/db/V17__general_config_version.sql 完全一致，供 dev / prod 手工执行。
-- 适用环境：dev / prod 新库与老库均可重复执行（CREATE TABLE IF NOT EXISTS）。
-- 每次保存，每个真正变化的配置行写一条历史，记录 version / 旧值 / 新值 / 操作 / 操作人 / 时间。
-- 一表三用：① 完整变更历史查询；② 各节点增量同步的变更清单（WHERE version > 上次版本）；
--   ③ 按版本回滚的依据（取该版本各行的 old_value 写回，回滚本身再追加 ROLLBACK 记录）。
-- 索引：idx_his_version(version,id) 增量拉取、idx_his_code(dict_type_code,id) 单项历史、
--   idx_his_time(create_time) 时间范围与历史清理。
-- 配套脚本：tbl_dict_version.sql（版本号单行表）。tbl_dict 11 列保持不变。
-- MySQL 5.7 兼容，无分号字符串，可被 Spring ScriptUtils 正确切分。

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
