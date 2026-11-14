-- =============================================================================
-- capability 六张表：租户列 tenant -> tenant_id 重命名（老库迁移脚本）
--
-- 背景：capability 各事件日志表历史上物理列名为 `tenant`，语义即租户ID，
--       与 tbl_client_session_report.tenant_id / tbl_feedback.tenant_id 同义但命名不一致。
--       本次统一为 tenant_id，消除歧义。
--
-- 适用范围：
--   - 【老库】已经执行过 20260903/tables.sql 且列名仍是 `tenant` 的环境 —— 执行本脚本。
--   - 【新库】20260903/tables.sql 已同步更新为 tenant_id —— **不要执行本脚本**（会报 Unknown column 'tenant'）。
--
-- 兼容性：MySQL 5.7.28+ / 8.0（ALTER TABLE ... CHANGE 与 RENAME INDEX 均 5.7 起支持）。
-- 执行方式：
--   docker exec -i mysql8 mysql -uroot -p"$DSH_DB_PASSWORD" --default-character-set=utf8mb4 testdb \
--     < external_docs/sql/20260906/rename_tenant_column.sql
--
-- 影响面：
--   - 纯列重命名，数据不动、行数不变，不丢数据。
--   - 埋点上传接口对外 JSON 字段本就叫 tenantId；DTO 已加 @JsonAlias("tenant") 兼容老客户端旧字段名。
--   - 前端零引用该列，无影响。
--
-- 前置：建议先备份（数据量大时 ALTER 会锁表，请在低峰执行）
--   CREATE TABLE tbl_plugin_install_log_bak_20260906 AS SELECT * FROM tbl_plugin_install_log;
-- =============================================================================

-- ---------- 1. 插件安装/卸载日志 ----------
ALTER TABLE tbl_plugin_install_log
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';
ALTER TABLE tbl_plugin_install_log
    RENAME INDEX idx_tenant TO idx_tenant_id;

-- ---------- 2. 插件调用日志 ----------
ALTER TABLE tbl_plugin_invoke_log
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';
ALTER TABLE tbl_plugin_invoke_log
    RENAME INDEX idx_tenant TO idx_tenant_id;

-- ---------- 3. 技能安装/卸载日志 ----------
ALTER TABLE tbl_skill_install_log
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';
ALTER TABLE tbl_skill_install_log
    RENAME INDEX idx_tenant TO idx_tenant_id;

-- ---------- 4. 技能调用日志 ----------
ALTER TABLE tbl_skill_invoke_log
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';
ALTER TABLE tbl_skill_invoke_log
    RENAME INDEX idx_tenant TO idx_tenant_id;

-- ---------- 5. 插件客户端安装现状 ----------
-- 该表无 idx_tenant 索引（查询走 uk_client_cap），只改列名
ALTER TABLE tbl_plugin_client_usage
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';

-- ---------- 6. 技能客户端安装现状 ----------
ALTER TABLE tbl_skill_client_usage
    CHANGE COLUMN tenant tenant_id VARCHAR(64) DEFAULT '' COMMENT '租户ID';

-- =============================================================================
-- 校验：以下查询应返回 6 行且 COLUMN_NAME 全为 tenant_id
-- SELECT TABLE_NAME, COLUMN_NAME FROM information_schema.COLUMNS
-- WHERE TABLE_SCHEMA = DATABASE()
--   AND TABLE_NAME IN ('tbl_plugin_install_log','tbl_plugin_invoke_log',
--                      'tbl_skill_install_log','tbl_skill_invoke_log',
--                      'tbl_plugin_client_usage','tbl_skill_client_usage')
--   AND COLUMN_NAME LIKE 'tenant%';
-- =============================================================================
