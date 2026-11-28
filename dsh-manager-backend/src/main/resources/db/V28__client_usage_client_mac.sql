-- =====================================================================
-- V28: 客户端快照两张表补 client_mac 列
--
-- 背景：
--   客户端上报的 clientId 改为「物理网卡 MAC 优先，取不到才回退持久化设备 ID」，
--   MAC 降级为展示辅助字段（仅供人工辨认设备，不参与任何唯一键）。
--   该 DDL 此前只存在于手工脚本 external_docs/sql/20261116/client_device_identity.sql，
--   没有进入 Flyway 迁移链，导致「用 Flyway 建库 / 只跑过 db/V*.sql」的环境里
--   tbl_plugin_client_usage / tbl_skill_client_usage 两张表缺 client_mac 列，
--   而 all_tables.sql（全新环境）本就含该列 —— 增量环境与全新环境结构不一致。
--
-- 兼容性：
--   MySQL 5.7 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 判断 +
--   PREPARE 动态执行，重复运行安全（幂等）。
--   列定义与 all_tables.sql 完全一致：NOT NULL DEFAULT ''，老客户端不上报时保持空串。
-- =====================================================================

-- ---------- 插件：客户端使用快照 ----------
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_plugin_client_usage'
           AND COLUMN_NAME = 'client_mac'),
  'SELECT 1',
  'ALTER TABLE tbl_plugin_client_usage
     ADD COLUMN client_mac VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''客户端 MAC（仅展示辅助信息，不参与唯一键）'' AFTER client_id'
);
PREPARE cap_client_mac_stmt1 FROM @ddl;
EXECUTE cap_client_mac_stmt1;
DEALLOCATE PREPARE cap_client_mac_stmt1;

-- ---------- 技能：客户端使用快照 ----------
SET @ddl = IF(
  EXISTS(SELECT 1 FROM information_schema.COLUMNS
         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'tbl_skill_client_usage'
           AND COLUMN_NAME = 'client_mac'),
  'SELECT 1',
  'ALTER TABLE tbl_skill_client_usage
     ADD COLUMN client_mac VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''客户端 MAC（仅展示辅助信息，不参与唯一键）'' AFTER client_id'
);
PREPARE cap_client_mac_stmt2 FROM @ddl;
EXECUTE cap_client_mac_stmt2;
DEALLOCATE PREPARE cap_client_mac_stmt2;
