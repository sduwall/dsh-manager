-- （过渡期脚本，已回退）把历史 MAC clientId 的客户端快照合并到临时 dev- 设备 ID。
--
-- ⚠️ 后续状态（2026-11-16 用户确认）：dev- 设备 ID 方案已回退，当前 clientId 口径为
-- 「物理网卡 MAC 优先」。本脚本只保留作为过渡期记录；若当前库还是 dev- 行，
-- 请改执行同目录下的 migrate_device_id_to_mac.sql。
--
-- 背景（过渡期）：client_id 曾从「第一个非回环网卡的 MAC」改为「持久化设备 ID」。
-- 改造前上报的行仍以 MAC 作为 client_id，改造后同一台机器以 dev- 开头的新 ID
-- 另起一行，管控端「客户端快照」会出现两条重复客户端。
--
-- 使用：执行前把下面三个变量改成实际映射关系（右值来自本机 AppData 下 device_id
-- 文件，或管控端新上报的 clientId）。脚本幂等，重复执行不会产生重复行。
--
-- 本地 testdb 当前映射（2026-11-16）：
--   旧 clientId / MAC = 00:15:5D:C1:7E:03
--   新 clientId       = dev-85194185706db27987dc212ec1f2f44b

SET @legacy_client_id = '00:15:5D:C1:7E:03';
SET @new_client_id = 'dev-85194185706db27987dc212ec1f2f44b';
SET @client_mac = @legacy_client_id;

-- 保险：禁止把同一标识迁移到自己，或把非 MAC 值当历史客户端。
SELECT IF(@legacy_client_id = @new_client_id,
          'ERROR: legacy 与 new clientId 相同，已中止',
          'OK: 开始合并') AS migrate_check;

START TRANSACTION;

-- ---------------------------------------------------------------------
-- tbl_plugin_client_usage
-- ---------------------------------------------------------------------
INSERT INTO `tbl_plugin_client_usage`
    (cap_code, cap_version, tenant_id, user_id, user_name,
     client_id, client_mac, client_ip, profile,
     is_used, is_called, last_active_time, create_time, update_time)
SELECT s.cap_code, s.cap_version, s.tenant_id, s.user_id, s.user_name,
       @new_client_id, @client_mac, s.client_ip, s.profile,
       s.is_used, s.is_called, s.last_active_time, s.create_time, NOW()
FROM `tbl_plugin_client_usage` s
WHERE s.client_id = @legacy_client_id
ON DUPLICATE KEY UPDATE
    cap_version = COALESCE(VALUES(cap_version), `tbl_plugin_client_usage`.cap_version),
    tenant_id = VALUES(tenant_id),
    user_id = VALUES(user_id),
    user_name = VALUES(user_name),
    client_mac = CASE WHEN VALUES(client_mac) = '' THEN `tbl_plugin_client_usage`.client_mac ELSE VALUES(client_mac) END,
    client_ip = VALUES(client_ip),
    last_active_time = CASE
        WHEN VALUES(last_active_time) > `tbl_plugin_client_usage`.last_active_time THEN VALUES(last_active_time)
        ELSE `tbl_plugin_client_usage`.last_active_time END,
    update_time = NOW();

DELETE FROM `tbl_plugin_client_usage` WHERE client_id = @legacy_client_id;

-- ---------------------------------------------------------------------
-- tbl_skill_client_usage
-- ---------------------------------------------------------------------
INSERT INTO `tbl_skill_client_usage`
    (cap_code, cap_version, tenant_id, user_id, user_name,
     client_id, client_mac, client_ip, profile,
     is_used, is_called, last_active_time, create_time, update_time)
SELECT s.cap_code, s.cap_version, s.tenant_id, s.user_id, s.user_name,
       @new_client_id, @client_mac, s.client_ip, s.profile,
       s.is_used, s.is_called, s.last_active_time, s.create_time, NOW()
FROM `tbl_skill_client_usage` s
WHERE s.client_id = @legacy_client_id
ON DUPLICATE KEY UPDATE
    cap_version = COALESCE(VALUES(cap_version), `tbl_skill_client_usage`.cap_version),
    tenant_id = VALUES(tenant_id),
    user_id = VALUES(user_id),
    user_name = VALUES(user_name),
    client_mac = CASE WHEN VALUES(client_mac) = '' THEN `tbl_skill_client_usage`.client_mac ELSE VALUES(client_mac) END,
    client_ip = VALUES(client_ip),
    last_active_time = CASE
        WHEN VALUES(last_active_time) > `tbl_skill_client_usage`.last_active_time THEN VALUES(last_active_time)
        ELSE `tbl_skill_client_usage`.last_active_time END,
    update_time = NOW();

DELETE FROM `tbl_skill_client_usage` WHERE client_id = @legacy_client_id;

-- 回填新客户端已有行的 MAC（历史行没带 client_mac 时也能显示设备）。
UPDATE `tbl_plugin_client_usage`
SET client_mac = @client_mac
WHERE client_id = @new_client_id AND (client_mac IS NULL OR client_mac = '');

UPDATE `tbl_skill_client_usage`
SET client_mac = @client_mac
WHERE client_id = @new_client_id AND (client_mac IS NULL OR client_mac = '');

COMMIT;

SELECT client_id, client_mac, client_ip, profile, COUNT(*) AS rows_count
FROM (
    SELECT client_id, client_mac, client_ip, profile FROM `tbl_plugin_client_usage`
    UNION ALL
    SELECT client_id, client_mac, client_ip, profile FROM `tbl_skill_client_usage`
) u
WHERE client_id IN (@legacy_client_id, @new_client_id)
GROUP BY client_id, client_mac, client_ip, profile;
