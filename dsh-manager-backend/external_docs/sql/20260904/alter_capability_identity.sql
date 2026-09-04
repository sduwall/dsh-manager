-- ============================================================================
-- 能力项归类规则调整：capName 优先、capCode 次之、capCode 为空视为同一个能力
-- ----------------------------------------------------------------------------
-- 背景：原目录表唯一键为 uk_cap_code(cap_code)，导致「同一个能力（同名）因为
--       capCode 不同或为空」被注册成多条，明细页左侧列表出现重复项。
--
-- 新归类规则（判定顺序）：
--   1. 先按 capName 归组            —— 名称不同即为不同能力
--   2. 名称相同再看 capCode          —— (名称, 编码) 共同决定唯一
--   3. capCode 为空 → 用 capName 兜底作为身份码 → 同名空码归并为一个能力
--
-- 实现要点：
--   - 目录表唯一键 uk_cap_code(cap_code) → uk_name_code(cap_name, cap_code)
--   - 应用层保证：写入目录表前把空 capCode 兜底为 capName，
--     因此 cap_code 列仍然非空，日志表（install/invoke）沿用 cap_code 关联，无需改表。
--   - 幂等：可重复执行。
-- ============================================================================

SET @db := DATABASE();

-- ---------------------------- tbl_plugin_info ----------------------------
SET @exist := (SELECT COUNT(*) FROM information_schema.STATISTICS
               WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'tbl_plugin_info'
                 AND INDEX_NAME = 'uk_cap_code');
SET @sql := IF(@exist > 0,
    'ALTER TABLE `tbl_plugin_info` DROP INDEX `uk_cap_code`, ADD UNIQUE KEY `uk_name_code` (`cap_name`, `cap_code`)',
    'SELECT ''skip: tbl_plugin_info.uk_cap_code not found''');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------- tbl_skill_info -----------------------------
SET @exist := (SELECT COUNT(*) FROM information_schema.STATISTICS
               WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'tbl_skill_info'
                 AND INDEX_NAME = 'uk_cap_code');
SET @sql := IF(@exist > 0,
    'ALTER TABLE `tbl_skill_info` DROP INDEX `uk_cap_code`, ADD UNIQUE KEY `uk_name_code` (`cap_name`, `cap_code`)',
    'SELECT ''skip: tbl_skill_info.uk_cap_code not found''');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ---------------------------- 结果校验 -----------------------------------
SELECT TABLE_NAME, INDEX_NAME, COLUMN_NAME, SEQ_IN_INDEX
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = @db
  AND TABLE_NAME IN ('tbl_plugin_info', 'tbl_skill_info')
  AND INDEX_NAME = 'uk_name_code'
ORDER BY TABLE_NAME, SEQ_IN_INDEX;
