-- C3 收尾：真·可安装市场目录表（运营可维护的静态数据源）。
-- 与 V13__create_plugin_catalog.sql 内容一致，供手动执行（无 Flyway/Liquibase 时的手写迁移）。
CREATE TABLE IF NOT EXISTS tbl_plugin_catalog (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    cap_code        VARCHAR(64)   NOT NULL COMMENT '能力唯一码，如 dsh-wall-notifier（与上报 capCode 对应）',
    name            VARCHAR(128)  NOT NULL,
    description     VARCHAR(512)  DEFAULT '' COMMENT '一句话简介',
    cap_type        VARCHAR(16)   NOT NULL DEFAULT 'PLUGIN' COMMENT 'PLUGIN / SKILL / RECIPE',
    version         VARCHAR(32)   NOT NULL DEFAULT '1.0.0',
    author          VARCHAR(64)   DEFAULT '' COMMENT '维护者',
    download_url    VARCHAR(512)  DEFAULT '' COMMENT '获取地址（git / npm / 市场详情页）',
    install_method  VARCHAR(32)   DEFAULT 'market' COMMENT 'market / npm / git / manual',
    tags            VARCHAR(255)  DEFAULT '' COMMENT '逗号分隔标签',
    cover           VARCHAR(512)  DEFAULT '' COMMENT '封面图 URL',
    status          TINYINT       NOT NULL DEFAULT 1 COMMENT '1=上架 0=下架',
    create_time     DATETIME      NOT NULL,
    update_time     DATETIME      NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cap_code (cap_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '插件/技能/Recipe 市场目录（运营可维护，服务端不自动改）';

INSERT INTO tbl_plugin_catalog (cap_code, name, description, cap_type, version, author, download_url, install_method, tags, cover, status, create_time, update_time)
VALUES
('dsh-wall-notifier', 'Wall 通知中心', '多通道通知（SMTP / 飞书 / HTTP / IM webhook），覆盖 login、heartbeat、close、failure 事件。', 'PLUGIN', '1.0.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'notification,email,feishu', '', 1, NOW(), NOW()),
('dsh-client-info', '客户端信息上报', '采集并上报客户端环境信息，lazy 加载 notifier，覆盖登录/心跳/退出/失败通知事件。', 'PLUGIN', '1.0.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'telemetry,client-info', '', 1, NOW(), NOW()),
('dsh-auto-backup', '配置自动备份', '示例 Recipe：定时把当前 dsh 配置打包备份到本地指定目录。', 'RECIPE', '0.1.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'backup,recipe', '', 1, NOW(), NOW()),
('dsh-notion-sync', 'Notion 同步技能', '示例 SKILL：把本地笔记同步到 Notion 数据库。', 'SKILL', '0.2.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'notion,sync,skill', '', 1, NOW(), NOW())
ON DUPLICATE KEY UPDATE
    name           = VALUES(name),
    description    = VALUES(description),
    cap_type       = VALUES(cap_type),
    version        = VALUES(version),
    author         = VALUES(author),
    download_url   = VALUES(download_url),
    install_method = VALUES(install_method),
    tags           = VALUES(tags),
    cover          = VALUES(cover),
    status         = VALUES(status),
    update_time    = NOW();
