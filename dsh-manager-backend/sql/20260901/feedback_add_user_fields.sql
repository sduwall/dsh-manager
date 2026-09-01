-- =====================================================================
-- 反馈表追加用户维度字段（20260901，幂等，可重复执行）
-- 参考 tbl_client_session_report: user_id / user_name / department / tenant_id
-- 适用：tbl_feedback 已存在、需在线追加列的生产库（不使用 Flyway）
-- 说明：列名均非内网保留字，沿用 client_session_report 的命名，不加 dsh_ 前缀
-- =====================================================================

SET @db = DATABASE();

-- user_id
SET @c = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=@db AND table_name='tbl_feedback' AND column_name='user_id');
SET @sql = IF(@c=0, 'ALTER TABLE tbl_feedback ADD COLUMN user_id VARCHAR(64) DEFAULT NULL COMMENT ''用户ID''', 'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- user_name
SET @c = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=@db AND table_name='tbl_feedback' AND column_name='user_name');
SET @sql = IF(@c=0, 'ALTER TABLE tbl_feedback ADD COLUMN user_name VARCHAR(128) DEFAULT NULL COMMENT ''用户名''', 'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- department
SET @c = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=@db AND table_name='tbl_feedback' AND column_name='department');
SET @sql = IF(@c=0, 'ALTER TABLE tbl_feedback ADD COLUMN department VARCHAR(128) DEFAULT NULL COMMENT ''部门''', 'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- tenant_id
SET @c = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=@db AND table_name='tbl_feedback' AND column_name='tenant_id');
SET @sql = IF(@c=0, 'ALTER TABLE tbl_feedback ADD COLUMN tenant_id VARCHAR(64) DEFAULT NULL COMMENT ''租户ID''', 'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- 索引（便于按用户/租户检索反馈）
SET @c = (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=@db AND table_name='tbl_feedback' AND index_name='idx_user_id');
SET @sql = IF(@c=0, 'ALTER TABLE tbl_feedback ADD INDEX idx_user_id (user_id)', 'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @c = (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=@db AND table_name='tbl_feedback' AND index_name='idx_tenant_id');
SET @sql = IF(@c=0, 'ALTER TABLE tbl_feedback ADD INDEX idx_tenant_id (tenant_id)', 'SELECT 1');
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;
