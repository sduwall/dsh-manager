-- V47：依赖节点清单改为库表维护（不再写死在配置文件里，改完即时生效）
-- 管控端「运行状态 → 节点配置」可增删改；后端每 10s 刷新一次缓存，避免每次体检都查表。

CREATE TABLE IF NOT EXISTS `tbl_monitor_node`
(
    `id`          BIGINT       NOT NULL AUTO_INCREMENT,
    `node_type`   VARCHAR(16)  NOT NULL COMMENT 'MYSQL / REDIS',
    `host`        VARCHAR(160) NOT NULL COMMENT '主机名或 IP',
    `port`        INT          NOT NULL COMMENT '端口',
    `label`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '备注，如 主库 / 只读副本 / node-1',
    `enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '1 参与探测，0 暂停',
    `sort_order`  INT          NOT NULL DEFAULT 0,
    `create_time` DATETIME     NOT NULL,
    `update_time` DATETIME     NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_node` (`node_type`, `host`, `port`),
    KEY `idx_type_enabled` (`node_type`, `enabled`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='运行状态-依赖节点清单';

INSERT IGNORE INTO `tbl_oidc_permission` (`permission_code`, `permission_name`, `description`)
VALUES ('system:monitor:manage', '运行状态-依赖节点维护', '维护 MySQL / Redis 节点清单，供运行状态逐节点探测');

INSERT IGNORE INTO `tbl_oidc_role_permission` (`role_code`, `permission_code`)
VALUES ('ADMIN', 'system:monitor:manage'),
       ('SYSTEM_CONFIG', 'system:monitor:manage');
