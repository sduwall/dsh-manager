-- 把短暂使用 dev- 持久化设备 ID 的客户端快照合并回「物理网卡 MAC」clientId。
--
-- 背景：clientId 的历史口径是网卡 MAC。中途曾改为 dev- 设备 ID，
-- 用户确认后已回退为「物理网卡优先的 MAC」。本脚本把这段过渡期产生的
-- dev- 行合并回当前物理 MAC，保证管控端只显示一台客户端。
--
-- 使用：按实际映射修改下面变量后执行；脚本幂等，重复执行不会产生重复行。
--   旧 clientId / deviceId = dev-85194185706db27987dc212ec1f2f44b
--   新 clientId / MAC      = 8C:17:59:4C:D7:1D  （Intel Wi-Fi 6E AX211，物理网卡）

SET @legacy_client_id = 'dev-85194185706db27987dc212ec1f2f44b';
SET @new_client_id = '8C:17:59:4C:D7:1D';
SET @client_mac = @new_client_id;

SELECT IF(@legacy_client_id = @new_client_id,
          'ERROR: legacy 与 new clientId 相同，已中止',
          'OK: 开始合并') AS migrate_check;

START TRANSACTION;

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
