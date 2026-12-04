-- V50：记录通知发布时的投递覆盖范围
--
-- 目的：列表上除了「已读 N 人 / M 台」，还要能看出「本来该送到 N 个账号 / M 台设备」，
-- 否则不知道是没人读还是根本没送到。
--
-- 口径：push_user_count = 发布时目标账号数（USER=1，GROUP=组内成员数，ALL=0 表示全员，另按 target_type 判断）
--       push_client_count = 发布时目标设备数（CLIENT=1，GROUP=组内成员登录过的设备数，ALL/USER=0）
ALTER TABLE `tbl_notice`
    ADD COLUMN `push_user_count` INT NOT NULL DEFAULT 0 COMMENT '发布时目标账号数' AFTER `target_key`,
    ADD COLUMN `push_client_count` INT NOT NULL DEFAULT 0 COMMENT '发布时目标设备数' AFTER `push_user_count`;
