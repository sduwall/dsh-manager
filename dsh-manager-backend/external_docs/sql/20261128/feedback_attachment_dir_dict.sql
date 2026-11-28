-- ---------------------------------------------------------------------------
-- 反馈截图附件存储路径（通用配置项）
--
-- 与其它 tbl_dict 配置项一致：不新增表结构、不改 tbl_dict 的 11 列。
-- 这行缺失时后端启动自愈会幂等补种（GeneralSettingService.ensureFeedbackAttachmentSetting），
-- 本脚本用于手工初始化 / 核对当前值。
--
-- 值语义：
--   相对路径（./data/feedback-attachments）→ 以后端进程工作目录为基准，单实例本地部署适用；
--   绝对路径（/mnt/shared/feedback-attachments）→ 多集群挂共享存储时用，各节点指向同一份文件；
--   留空 → 回退启动配置 dsh.feedback.attachment-dir。
--
-- 改完即时生效、无需重启：各节点通过 Redis Pub/Sub 广播 + 15s 版本探测收敛。
-- 注意：切换目录只影响之后的上传，旧附件需先把文件迁移到新根目录再切换。
-- ---------------------------------------------------------------------------
INSERT INTO `tbl_dict`
    (`dict_type_code`, `dict_value`, `dict_type_name`, `crt_usr_id`, `crt_usr`, `create_time`, `update_time`, `deleted`, `upt_usr_id`, `upt_usr`)
SELECT 'feedbackAttachmentDir', './data/feedback-attachments', '意见反馈', 'system', 'system', NOW(), NOW(), 0, 'system', 'system'
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM `tbl_dict`
    WHERE `dict_type_code` = 'feedbackAttachmentDir' AND `deleted` = 0
);
