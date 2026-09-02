-- =====================================================================
-- 修复双重 UTF-8 编码（Mojibake）数据
--
-- 现象：中文显示为乱码如 è®¾ç½®æ¨¡å—ä¸Žç¨³å®šæ€§æ›´æ–° / æ–‡ä»¶åŠ å¯†
-- 根因：UTF-8 编码的 SQL 脚本通过 latin1 连接执行，每个 UTF-8 字节被当成
--       Latin-1 字符再存一次 UTF-8（双重编码）。正确 CJK 是 E4-E9 三字节，
--       乱码则含 C2/C3 开头的双字节（Latin-1 字符的 UTF-8 形态）。
--
-- 修复方式：CONVERT(... USING latin1) 还原 → 再转 utf8mb4（对正常数据此操作会损坏，故仅命中乱码行）
-- 检测条件：HEX(col) REGEXP 'C[23][0-9A-F]{2}' 即含 Latin-1 字符残留
-- 执行方式：docker exec -i mysql8 mysql --default-character-set=utf8mb4 testdb < 本文件
-- =====================================================================

-- 版本发布说明
UPDATE tbl_release_note SET
  dsh_title      = CONVERT(CAST(CONVERT(dsh_title      USING latin1) AS BINARY) USING utf8mb4),
  dsh_content_md = CONVERT(CAST(CONVERT(dsh_content_md USING latin1) AS BINARY) USING utf8mb4)
WHERE HEX(dsh_title)      REGEXP 'C[23][0-9A-F]{2}'
   OR HEX(dsh_content_md) REGEXP 'C[23][0-9A-F]{2}';

-- 插件信息
UPDATE tbl_plugin_info SET
  cap_name        = CONVERT(CAST(CONVERT(cap_name        USING latin1) AS BINARY) USING utf8mb4),
  cap_description = CONVERT(CAST(CONVERT(cap_description USING latin1) AS BINARY) USING utf8mb4)
WHERE HEX(cap_name)        REGEXP 'C[23][0-9A-F]{2}'
   OR HEX(cap_description) REGEXP 'C[23][0-9A-F]{2}';

-- 技能信息
UPDATE tbl_skill_info SET
  cap_name        = CONVERT(CAST(CONVERT(cap_name        USING latin1) AS BINARY) USING utf8mb4),
  cap_description = CONVERT(CAST(CONVERT(cap_description USING latin1) AS BINARY) USING utf8mb4)
WHERE HEX(cap_name)        REGEXP 'C[23][0-9A-F]{2}'
   OR HEX(cap_description) REGEXP 'C[23][0-9A-F]{2}';

-- 复检（应全部为 0）
SELECT 'tbl_release_note' AS tbl, COUNT(*) AS bad_rows FROM tbl_release_note WHERE HEX(dsh_title) REGEXP 'C[23][0-9A-F]{2}' OR HEX(dsh_content_md) REGEXP 'C[23][0-9A-F]{2}'
UNION ALL SELECT 'tbl_plugin_info', COUNT(*) FROM tbl_plugin_info WHERE HEX(cap_name) REGEXP 'C[23][0-9A-F]{2}' OR HEX(cap_description) REGEXP 'C[23][0-9A-F]{2}'
UNION ALL SELECT 'tbl_skill_info',  COUNT(*) FROM tbl_skill_info  WHERE HEX(cap_name) REGEXP 'C[23][0-9A-F]{2}' OR HEX(cap_description) REGEXP 'C[23][0-9A-F]{2}';
