-- （历史方案，已回退）client_id 曾由「本机 MAC」改为「持久化设备 ID」，MAC 降级为展示辅助字段。
--
-- ⚠️ 后续状态（2026-11-16 用户确认）：本方案已回退，当前 clientId 口径为
-- 「物理网卡 MAC 优先，取不到才回退持久化设备 ID」。本脚本仅保留用于说明 client_mac
-- 列的来源；若要从 dev- 行迁回物理 MAC，请执行同目录下的 migrate_device_id_to_mac.sql。
--
-- 背景（历史方案的问题）：
--   桌面端原先把「第一个非回环网卡的 MAC」当作 clientId 上报。MAC 会漂移——
--   多网卡 / 虚拟网卡（WSL、Hyper-V、VPN）的枚举顺序不保证，Windows 还会对
--   Wi-Fi 启用随机 MAC。而 client_id 是快照唯一键 uk_client_cap(client_id, profile,
--   cap_code) 的前导列，一漂移就把同一台机器在管控台拆成多个客户端，历史快照断链、
--   「在用能力」归零重算。配置云同步的 deviceId 也用同一个值，同样受影响。
--
-- 改造：
--   1) 客户端上报的 clientId 改为持久化的随机设备 ID（首次启动生成后落盘，不再变化）；
--   2) MAC 单独上报为 clientMac，只作人工辨认设备的辅助信息，不参与任何唯一键；
--   3) 客户端快照两张表新增 client_mac 列，缺省空串（老客户端不上报时保持为空）。
--
-- 存量数据处理：
--   历史行的 client_id 是当时的 MAC 值，与新的设备 ID 无法自动对应，因此
--   **不做自动合并**。历史行会作为「旧客户端」继续保留在管控端列表中，
--   新客户端从本次改造后的首次上报起另起一行。如需合并，按 MAC → 设备 ID
--   人工映射后执行 UPDATE。
--
-- 兼容说明：脚本幂等，可重复执行。

SET @db = DATABASE();

-- ---------------------------------------------------------------------
-- tbl_plugin_client_usage
-- ---------------------------------------------------------------------
SET @ddl = (SELECT IF(
  COUNT(*) = 0,
  'ALTER TABLE `tbl_plugin_client_usage` ADD COLUMN `client_mac` varchar(64) NOT NULL DEFAULT '''' COMMENT ''客户端 MAC（仅展示辅助信息，不参与唯一键）'' AFTER `client_id`',
  'DO 0'
) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'tbl_plugin_client_usage' AND COLUMN_NAME = 'client_mac');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------------------------------------------------
-- tbl_skill_client_usage
-- ---------------------------------------------------------------------
SET @ddl = (SELECT IF(
  COUNT(*) = 0,
  'ALTER TABLE `tbl_skill_client_usage` ADD COLUMN `client_mac` varchar(64) NOT NULL DEFAULT '''' COMMENT ''客户端 MAC（仅展示辅助信息，不参与唯一键）'' AFTER `client_id`',
  'DO 0'
) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'tbl_skill_client_usage' AND COLUMN_NAME = 'client_mac');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
