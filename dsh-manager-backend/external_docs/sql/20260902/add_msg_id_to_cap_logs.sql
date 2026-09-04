-- 为技能/插件 4 张日志表补埋点幂等键 message_id
-- 作用：埋点消费任务重放（位点回拨/重置）时，同一 messageId 只入库一次
-- 说明：message_id 允许为 NULL，原有上传接口不带 messageId 时不受唯一索引影响
--       （MySQL 唯一索引对多个 NULL 值不去重）
-- 注意：本脚本包含 ADD COLUMN / ADD UNIQUE KEY，仅执行一次，不可重复执行

ALTER TABLE tbl_plugin_install_log
    ADD COLUMN message_id VARCHAR(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）' AFTER id,
    ADD UNIQUE KEY uk_msg_id (message_id);

ALTER TABLE tbl_plugin_invoke_log
    ADD COLUMN message_id VARCHAR(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）' AFTER id,
    ADD UNIQUE KEY uk_msg_id (message_id);

ALTER TABLE tbl_skill_install_log
    ADD COLUMN message_id VARCHAR(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）' AFTER id,
    ADD UNIQUE KEY uk_msg_id (message_id);

ALTER TABLE tbl_skill_invoke_log
    ADD COLUMN message_id VARCHAR(64) DEFAULT NULL COMMENT '埋点 messageId（幂等键；直传接口为 NULL）' AFTER id,
    ADD UNIQUE KEY uk_msg_id (message_id);
