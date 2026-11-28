-- =====================================================================
-- V25: 反馈对话流 tbl_feedback_reply
--
-- 背景：反馈从「一锤子提交」升级为「双向闭环」——管控端管理员可回复真实内容，
--       客户端用户可追评，两端按时间正序看到完整聊天记录。
--
-- 设计：
--   1) 一条记录 = 一条消息；sender_type 区分 USER(用户追评) / ADMIN(管理员回复)
--      / SYSTEM(状态流转轨迹)。原始反馈正文仍在 tbl_feedback.dsh_content，
--      作为对话的第 0 条消息，避免历史数据迁移。
--   2) 状态流转写 SYSTEM 消息，聊天记录里可直接看到「谁在何时把状态改成什么」，
--      解决原实现只有 update_by/update_time、无轨迹的问题。
--   3) feedback_id + create_time + id 联合索引：详情按反馈拉全量消息按时间正序，
--      列表回复数用相关子查询（见 FeedbackMapper.xml），无 N+1。
--   4) dsh_content 规避 MySQL 保留字 content，与 tbl_feedback 保持一致。
--
-- 幂等：CREATE TABLE IF NOT EXISTS，重复执行无副作用。
-- =====================================================================

CREATE TABLE IF NOT EXISTS tbl_feedback_reply (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    feedback_id  BIGINT       NOT NULL                COMMENT '反馈ID(tbl_feedback.id)',
    sender_type  VARCHAR(16)  NOT NULL                COMMENT '发送方: USER用户追评/ADMIN管理员回复/SYSTEM状态轨迹',
    sender_id    VARCHAR(64)  DEFAULT NULL            COMMENT '发送方OIDC sub(SYSTEM为操作人)',
    sender_name  VARCHAR(128) DEFAULT NULL            COMMENT '发送方展示名',
    dsh_content  VARCHAR(1000) NOT NULL               COMMENT '消息内容(规避保留字content)',
    create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '消息时间',
    PRIMARY KEY (id),
    KEY idx_feedback_time (feedback_id, create_time, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='反馈对话流(回复/追评/状态轨迹)';
