-- C3 收尾：真·可安装市场目录表（运营可维护的静态数据源，与能力分析日志解耦）。
CREATE TABLE IF NOT EXISTS tbl_plugin_catalog (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    cap_code        VARCHAR(64)   NOT NULL COMMENT '能力唯一码，如 dsh-wall-notifier（与上报 capCode 对应）',
    name            VARCHAR(128)  NOT NULL,
    description     VARCHAR(512)  DEFAULT '' COMMENT '一句话简介',
    cap_type        VARCHAR(16)   NOT NULL DEFAULT 'PLUGIN' COMMENT 'PLUGIN / SKILL / RECIPE',
    version         VARCHAR(32)   NOT NULL DEFAULT '1.0.0',
    author          VARCHAR(64)   DEFAULT '' COMMENT '维护者',
    download_url    VARCHAR(512)  DEFAULT '' COMMENT '获取地址（git / npm / 市场详情页）',
    install_spec    VARCHAR(255)  DEFAULT '' COMMENT '可安装的 pnpm 依赖规格（npm 包名 / git+URL#path:子目录 / file:路径）；为空=不可一键安装',
    install_method  VARCHAR(32)   DEFAULT 'market' COMMENT 'market / npm / git / manual / server（server=由管控端存储分发）',
    tags            VARCHAR(255)  DEFAULT '' COMMENT '逗号分隔标签',
    cover           VARCHAR(512)  DEFAULT '' COMMENT '封面图 URL',
    status          TINYINT       NOT NULL DEFAULT 1 COMMENT '1=上架 0=下架',
    create_time     DATETIME      NOT NULL,
    update_time     DATETIME      NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cap_code (cap_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '插件/技能/Recipe 市场目录（运营可维护，服务端不自动改）';

-- 种子数据：仅补齐缺失的条目，绝不覆盖运营已在管控端修改过的行。
--
-- 这里刻意不用 ON DUPLICATE KEY UPDATE —— 该写法会在每次服务启动时把
-- name/description/install_method/status 等运营可编辑字段重置回种子值，
-- 导致运营的修改在重启后丢失。INSERT IGNORE 只在 cap_code 不存在时插入新行，
-- 已存在的行（含运营修改过的）原样保留。相关修正在 V14 中以「仅当仍是旧错值」为条件执行。
INSERT IGNORE INTO tbl_plugin_catalog (cap_code, name, description, cap_type, version, author, download_url, install_method, tags, cover, status, create_time, update_time)
VALUES
('dsh-wall-notifier', 'Wall 通知中心', '多通道通知（SMTP / 飞书 / HTTP / IM webhook），覆盖 login、heartbeat、close、failure 事件。', 'PLUGIN', '1.0.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'notification,email,feishu', '', 1, NOW(), NOW()),
('dsh-client-info', '客户端信息上报', '采集并上报客户端环境信息，lazy 加载 notifier，覆盖登录/心跳/退出/失败通知事件。', 'PLUGIN', '1.0.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'telemetry,client-info', '', 1, NOW(), NOW()),
('dsh-auto-backup', '配置自动备份', '示例 Recipe：定时把当前 dsh 配置打包备份到本地指定目录。', 'RECIPE', '0.1.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'backup,recipe', '', 1, NOW(), NOW()),
('dsh-notion-sync', 'Notion 同步技能', '示例 SKILL：把本地笔记同步到 Notion 数据库。', 'SKILL', '0.2.0', 'walls', 'https://gitee.com/sduwall/dsh-plugins-public', 'git', 'notion,sync,skill', '', 1, NOW(), NOW());
