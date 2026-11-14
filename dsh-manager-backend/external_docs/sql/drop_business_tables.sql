-- =====================================================================
-- 重建前清理脚本：仅删除 19 张业务表
-- 配套：external_docs/sql/all_tables.sql（删除后紧接执行它完成重建）
-- 数据库：testdb（本地 MySQL 5.7.28，容器 3d415d31f275_mysql5，密码见 DSH_DB_PASSWORD 环境变量）
-- ⚠️ 字符集：容器内 mysql 客户端默认字符集为 latin1，导入前务必给客户端加
--   --default-character-set=utf8mb4，否则 UTF-8 中文会按 latin1 解释写入 → 双编码乱码
--   （表 COMMENT 与中文数据列都会中招）。JDBC 连接串已含 characterEncoding=utf8 不受影响。
-- =====================================================================
-- 说明：本地已关闭 Flyway（application-local.yml: spring.flyway.enabled=false），
--   库完全由本脚本手动维护，不存在 flyway_schema_history 冲突问题，无需保留该表。
-- =====================================================================

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS
  `tbl_client_session_report`,
  `tbl_client_session_report_log`,
  `tbl_model_info`,
  `tbl_release_note`,
  `tbl_feedback`,
  `tbl_api_rate_limit`,
  `tbl_api_rate_limit_setting`,
  `tbl_api_rate_limit_counter`,
  `tbl_track_config`,
  `tbl_track_events`,
  `tbl_track_consumer_offset`,
  `tbl_plugin_info`,
  `tbl_plugin_install_log`,
  `tbl_plugin_invoke_log`,
  `tbl_plugin_client_usage`,
  `tbl_skill_info`,
  `tbl_skill_install_log`,
  `tbl_skill_invoke_log`,
  `tbl_skill_client_usage`;
SET FOREIGN_KEY_CHECKS = 1;

-- 完成后请紧接执行（务必带 --default-character-set=utf8mb4 防止中文乱码）：
--   docker exec -i 3d415d31f275_mysql5 mysql --default-character-set=utf8mb4 -uroot -p"$DSH_DB_PASSWORD" testdb < external_docs/sql/all_tables.sql
