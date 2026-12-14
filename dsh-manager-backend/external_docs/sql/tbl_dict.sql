-- 通用配置字典表 tbl_dict（单表脚本）
-- 与 resources/db/V16__general_dict.sql 的表结构、索引与种子一致，供手动执行（手工建库环境 不启用 spring.sql.init）。
-- 适用环境：手工建库环境 新库可直接执行本脚本；老库重复执行同样安全（自动补齐缺失索引）。
-- 执行方式：
--   docker exec -i mysql8 mysql -uroot -p<pwd> --default-character-set=utf8mb4 <库名> \
--     < external_docs/sql/tbl_dict.sql
--
-- 表结构严格沿用既有字典表定义（11 列）：不新增列、不修改 dict_value 的 varchar(100)。
--   一行 = 一个配置项：
--     dict_type_name 相等的行 -> 管控端归入同一个「块」
--     dict_type_code          -> 配置名称（也是前端提交时使用的字段名）
--     dict_value              -> 配置值（纯字符串，最长 100 字符）
--     deleted = 0             -> 有效行；1 为逻辑删除，不展示、不保存
--   控件的显示名 / 类型 / 范围 / 下拉选项由前端按 dict_type_code 内置，不落库。
-- 幂等性：CREATE TABLE IF NOT EXISTS + 条件式 ADD INDEX + INSERT ... WHERE NOT EXISTS。
--   dict_type_code 是普通索引（非唯一），INSERT IGNORE 无法去重，故用 NOT EXISTS 判存在；
--   重复执行不新增行、绝不覆盖运营在管控端保存的配置值；已存在的表会自动补齐两个新索引。
-- 新增配置项：只需 INSERT 一行，指定 dict_type_name（归入哪块）、dict_type_code、dict_value；
--   前端未内置该 code 的控件 schema 时会自动降级为文本框，前后端无需改代码。
-- 集群同步：各节点内存缓存由 Redis 发布订阅即时刷新 + 定时轮询兜底（见 GeneralSettingService）。
-- 索引：PRIMARY(id) / idx_dict_type_code / idx_dict_value /
--   idx_dict_type_name_code(dict_type_name,dict_type_code,deleted) / idx_dict_deleted_id(deleted,id)。
--   逐项理由见 V16 脚本头部注释；老库由 information_schema + PREPARE 条件式补齐。
-- MySQL 5.7 兼容：无 ADD INDEX IF NOT EXISTS / CHECK / 窗口函数 / JSON 默认值。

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
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'authPermitAllPaths','/api/v1/auth/register','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='authPermitAllPaths' AND `deleted`=0);

-- OIDC 令牌时长（秒）：IdP 运行时 DB 优先，缺失/非法回退 application.yml 默认。
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcAccessTokenTtl','3600','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcAccessTokenTtl' AND `deleted`=0);
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcIdTokenTtl','3600','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcIdTokenTtl' AND `deleted`=0);
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcRefreshTokenTtl','2592000','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcRefreshTokenTtl' AND `deleted`=0);
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcCodeTtl','300','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcCodeTtl' AND `deleted`=0);
INSERT INTO `tbl_dict` (`dict_type_code`,`dict_value`,`dict_type_name`,`crt_usr`,`create_time`,`update_time`,`deleted`)
SELECT 'oidcSessionTtl','43200','鉴权与安全','system',NOW(),NOW(),0 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `tbl_dict` WHERE `dict_type_name`='鉴权与安全' AND `dict_type_code`='oidcSessionTtl' AND `deleted`=0);
