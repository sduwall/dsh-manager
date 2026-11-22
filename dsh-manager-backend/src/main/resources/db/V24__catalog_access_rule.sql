-- V24：为市场目录条目增加「访问条件」access_rule。
--
-- 背景：管控端需要为插件/技能指定「满足条件才能查询、安装、使用」的准入规则。
-- 条件维度包括客户端 MAC、IP、用户、租户、工作台；条件之间可配置为 AND / OR。
-- 客户端上报上下文（自报，软管控），服务端据此在「市场目录查询」与「包下载」两处过滤。
-- 管控端管理列表（/api/v1/plugin/list）与管理端下载不受此规则限制，便于运营。
--
-- 数据格式（JSON 字符串，空字符串表示不限制=默认全部可见可用）：
-- {
--   "logic": "AND",                         // AND | OR，多维度之间的组合关系
--   "conditions": [
--     {"type": "MAC",       "values": ["AA:BB:CC:DD:EE:FF"]},
--     {"type": "IP",        "values": ["192.168.1.10"]},
--     {"type": "USER",      "values": ["zhangsan"]},
--     {"type": "TENANT",    "values": ["tenant-a"]},
--     {"type": "WORKSPACE", "values": ["wall-web"]}
--   ]
-- }
-- 同一维度内多个值 = OR（命中任一即可）；维度之间按 logic 组合；
-- 某维度 values 为空数组则该维度不参与判定；conditions 为空 = 不限制。
--
-- 幂等性：verify profile 每次启动都会重跑本脚本，用 information_schema 判断 +
-- PREPARE 条件式补列，可重复执行。两张目录表都要加（V23 已按类型拆表）。

SET @ddl_plugin = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_catalog' AND COLUMN_NAME = 'access_rule'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_catalog ADD COLUMN access_rule VARCHAR(4000) NOT NULL DEFAULT '''' COMMENT ''访问条件JSON；空=不限制'' AFTER cover'
);
PREPARE ddl_plugin_stmt FROM @ddl_plugin;
EXECUTE ddl_plugin_stmt;
DEALLOCATE PREPARE ddl_plugin_stmt;

SET @ddl_skill = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_catalog' AND COLUMN_NAME = 'access_rule'),
  'SELECT 1',
  'ALTER TABLE tbl_skill_catalog ADD COLUMN access_rule VARCHAR(4000) NOT NULL DEFAULT '''' COMMENT ''访问条件JSON；空=不限制'' AFTER cover'
);
PREPARE ddl_skill_stmt FROM @ddl_skill;
EXECUTE ddl_skill_stmt;
DEALLOCATE PREPARE ddl_skill_stmt;
