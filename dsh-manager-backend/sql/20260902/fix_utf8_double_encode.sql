-- =====================================================================
-- 修复 tbl_release_note / tbl_feedback 双重 UTF-8 编码（Mojibake）
--
-- 现象：中文显示为乱码如 è®¾ç½®æ¨¡å—ä¸Žç¨³å®šæ€§æ›´æ–°
-- 根因：UTF-8 编码的 SQL 脚本通过 latin1 连接执行，
--       每个 UTF-8 字节被当成 Latin-1 字符再存一次 UTF-8（双重编码）
--
-- 修复方式：CONVERT(... USING latin1) 还原 → 再转 utf8mb4
-- 前置条件：确认数据确实是双重编码（HEX 以 C3A8/C3A7/C3A6 开头）
-- 执行方式：docker exec -i mysql8 mysql --default-character-set=utf8mb4 ...
-- =====================================================================

-- release_note
UPDATE tbl_release_note SET
  dsh_title     = CONVERT(CAST(CONVERT(dsh_title     USING latin1) AS BINARY) USING utf8mb4),
  dsh_content_md = CONVERT(CAST(CONVERT(dsh_content_md USING latin1) AS BINARY) USING utf8mb4)
WHERE dsh_title LIKE 'è%' OR dsh_title LIKE 'Ã%' LIMIT 1000;

-- feedback（如有同样问题）
-- UPDATE tbl_feedback SET
--   dsh_content  = CONVERT(CAST(CONVERT(dsh_content  USING latin1) AS BINARY) USING utf8mb4),
--   dsh_contact  = CONVERT(CAST(CONVERT(dsh_contact  USING latin1) AS BINARY) USING utf8mb4)
-- WHERE dsh_content LIKE 'è%' OR dsh_content LIKE 'Ã%' LIMIT 1000;
