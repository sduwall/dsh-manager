-- 通用配置全局版本号表 tbl_dict_version（单表脚本）
-- 与 resources/db/V17__general_config_version.sql 完全一致，供 dev / prod 手工执行。
-- 适用环境：dev / prod 新库与老库均可重复执行（CREATE TABLE IF NOT EXISTS + INSERT IGNORE）。
-- 作用：单行表（id=1）保存全局单调递增版本号。写配置时在同一事务内 +1，
--   各节点靠它 O(1) 判断自己是否落后，避免定时全表重载。
-- 注意：INSERT IGNORE 保证重跑绝不重置已有版本号，否则会造成集群版本回退。
-- 配套脚本：tbl_dict_his.sql（行级变更历史）。tbl_dict 11 列保持不变。
-- MySQL 5.7 兼容，无分号字符串，可被 Spring ScriptUtils 正确切分。

CREATE TABLE IF NOT EXISTS `tbl_dict_version` (
  `id` bigint(20) NOT NULL COMMENT '固定为 1',
  `version` bigint(20) NOT NULL DEFAULT '0' COMMENT '全局单调递增版本号',
  `update_time` datetime DEFAULT NULL COMMENT '最后自增时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通用配置全局版本号（单行）';

INSERT IGNORE INTO `tbl_dict_version` (`id`,`version`,`update_time`) VALUES (1, 0, NOW());
