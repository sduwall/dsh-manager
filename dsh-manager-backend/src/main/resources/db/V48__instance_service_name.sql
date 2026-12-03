-- V48：实例带「服务名」，运行状态页按服务分组展示
-- 原来只有 hostname:port，多类后端（dsh-manager-backend / 其它接入方）会挤在同一张表里，
-- 看不清哪台属于哪个服务。服务名取自 spring.application.name，缺省按后端服务名。

ALTER TABLE `tbl_instance_status`
    ADD COLUMN `service_name` VARCHAR(120) NOT NULL DEFAULT 'dsh-manager-backend'
        COMMENT '服务名（spring.application.name），用于按服务分组' AFTER `instance_id`;

ALTER TABLE `tbl_instance_status`
    ADD KEY `idx_service` (`service_name`);
