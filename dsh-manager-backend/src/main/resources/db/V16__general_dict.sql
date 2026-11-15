-- C5 通用配置字典表 tbl_dict
-- 表结构严格沿用既有字典表定义（11 列）：不新增列、不修改 dict_value 的 varchar(100)。
--   一行 = 一个配置项：
--     dict_type_name 相等的行 -> 管控端归入同一个「块」
--     dict_type_code          -> 配置名称（也是前端提交时使用的字段名）
--     dict_value              -> 配置值（纯字符串，最长 100 字符）
--     deleted = 0             -> 有效行；1 为逻辑删除，不展示、不保存
--   控件的显示名 / 类型 / 范围 / 下拉选项由前端按 dict_type_code 内置，不落库。
-- 幂等：CREATE TABLE IF NOT EXISTS + 条件式 ADD INDEX + INSERT ... WHERE NOT EXISTS。
--   本表 dict_type_code 为普通索引（非唯一），INSERT IGNORE 无法去重，故用 NOT EXISTS
--   按 (dict_type_name, dict_type_code) 判存在：重复执行不新增行、不覆盖运营改过的配置值。
-- verify profile 每次启动重跑本脚本，严禁 ON DUPLICATE KEY UPDATE。
-- MySQL 5.7 兼容：无 ADD INDEX IF NOT EXISTS / CHECK / 窗口函数 / JSON 默认值。
--
-- 【索引设计】按实际查询模式选择（SQL 见 GeneralSettingService、DictMapper 与下方种子）：
--   PRIMARY(id)             : save() 的 updateById 按主键更新；刷新时 ORDER BY id 天然走聚簇索引顺序。
--   idx_dict_type_code      : 按配置名 dict_type_code 单列查找（既有索引）。
--   idx_dict_type_name_code : (dict_type_name, dict_type_code, deleted) ——
--       ① 按块名取某一块配置 / 按 dict_type_name 分组（EXPLAIN 实测 ref 命中）；
--       ② 三列都在索引内，可覆盖下方 7 条种子的 NOT EXISTS 三条件等值。
--          小表上优化器按成本仍可能选更窄的 idx_dict_type_code，属正常现象。
--   idx_dict_deleted_id     : (deleted, id) —— refresh() 的 WHERE deleted=0 ORDER BY id，
--       InnoDB 二级索引以主键收尾天然有序、无需 filesort；实测 6 行有效 + 2000 行逻辑删除时，
--      扫描行数由 2006 降为 6。小表（全表 6 行）优化器仍走 PRIMARY，属正常现象。
--   dict_value 从不作为查询条件：既有 idx_dict_value 是历史遗留的冗余索引，保留不动以免偏离既有表设计。
--
-- 【老库升级】CREATE TABLE IF NOT EXISTS 只对全新库生效，已存在的表不会补索引。
--   故再用 information_schema.STATISTICS + PREPARE 条件式 ADD INDEX（仿 V14 范式）。
--   DDL 字符串内不含分号，Spring ScriptUtils 按 ';' 切分不会截断；重复执行时退化为 SELECT 1 空操作。

CREATE TABLE IF NOT EXISTS `tbl_dict` (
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通用配置字典（按 dict_type_name 分块）';

-- 老库补索引 1/2：按块名 + 配置名 + 有效标志精确定位。
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_dict' AND INDEX_NAME = 'idx_dict_type_name_code'),
  'SELECT 1',
  'ALTER TABLE tbl_dict ADD INDEX idx_dict_type_name_code (dict_type_name, dict_type_code, deleted)'
);
PREPARE dict_idx_stmt1 FROM @ddl;
EXECUTE dict_idx_stmt1;
DEALLOCATE PREPARE dict_idx_stmt1;

-- 老库补索引 2/2：刷新全量有效配置时过滤 + 排序。
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.STATISTICS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_dict' AND INDEX_NAME = 'idx_dict_deleted_id'),
  'SELECT 1',
  'ALTER TABLE tbl_dict ADD INDEX idx_dict_deleted_id (deleted, id)'
);
PREPARE dict_idx_stmt2 FROM @ddl;
EXECUTE dict_idx_stmt2;
DEALLOCATE PREPARE dict_idx_stmt2;

-- 通用配置初始化数据：四个块（平台与导航 / 列表与刷新 / 界面外观 / 鉴权与安全）。
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'platformName','客户端管控台','平台与导航','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='平台与导航' AND `dict_type_code`='platformName' AND `deleted`=0);

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'defaultHome','/online','平台与导航','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='平台与导航' AND `dict_type_code`='defaultHome' AND `deleted`=0);

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'pageSize','20','列表与刷新','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='列表与刷新' AND `dict_type_code`='pageSize' AND `deleted`=0);

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'refreshInterval','30','列表与刷新','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='列表与刷新' AND `dict_type_code`='refreshInterval' AND `deleted`=0);

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'themeHue','210','界面外观','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='界面外观' AND `dict_type_code`='themeHue' AND `deleted`=0);

INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'showReleaseDot','true','界面外观','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='界面外观' AND `dict_type_code`='showReleaseDot' AND `deleted`=0);

-- 鉴权与安全：AuthFilter 运行时唯一的匿名放行清单（见 AuthPermitPaths）。
-- 默认仅放行自助注册；在管控端「通用配置」改本行值即实时生效、无需重启。
-- NOT EXISTS 保证 verify profile 每次启动重跑本脚本也不会覆盖运营改过的清单。
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'authPermitAllPaths','/api/v1/auth/register','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='authPermitAllPaths' AND `deleted`=0);
