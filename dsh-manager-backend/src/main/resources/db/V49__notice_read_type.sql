-- V49：通知已读区分「管控端账号」与「桌面客户端」
-- 原来 tbl_notice_read 只有一个 reader 列，管控端 sub 与客户端 clientId 混在一张表里，
-- 列表上的「已读」成了「人数 + 台数」的混合值，看不出到底谁读过。
-- 这里补 reader_type，历史行按 tbl_oidc_user.sub 反推：命中即管控端，其余视为客户端。

ALTER TABLE `tbl_notice_read`
    ADD COLUMN `reader_type` VARCHAR(16) NOT NULL DEFAULT 'CONSOLE'
        COMMENT 'CONSOLE 管控端账号 / CLIENT 桌面客户端' AFTER `reader`;

UPDATE `tbl_notice_read`
SET `reader_type` = 'CLIENT'
WHERE `reader` NOT IN (SELECT `sub` FROM `tbl_oidc_user`);
