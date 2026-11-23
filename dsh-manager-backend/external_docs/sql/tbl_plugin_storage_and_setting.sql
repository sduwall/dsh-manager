-- C3 插件/技能分发中枢：本地存储元数据 + 分发设置表。
-- 字段结构与 resources/db/V15__plugin_storage_and_setting.sql 一致；说明文案按插件/技能共用语义更新。
-- V15 为已发布 Flyway 脚本，不改动内容以免 checksum 校验失败；本文件供手动执行（无 Flyway/Liquibase 时的手写迁移）。
-- 适用环境：未启用 spring.sql.init 的手工建库环境，建表全靠本目录脚本。
-- 幂等性：CREATE TABLE 均带 IF NOT EXISTS；INSERT 用 INSERT IGNORE（只补缺失键，不覆盖运营改过的值）。
-- 说明：管控端「通用配置」不共用本表，独立存于 tbl_dict（见 tbl_dict.sql / V16__general_dict.sql）。
-- 执行方式：
--   docker exec -i mysql8 mysql -uroot -p<pwd> --default-character-set=utf8mb4 <库名> \
--     < external_docs/sql/tbl_plugin_storage_and_setting.sql

-- ---------------------------------------------------------------------------
-- tbl_plugin_setting：分发设置（源 registry 基址 / 本地存储根目录）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tbl_plugin_setting (
    setting_key   VARCHAR(64)  NOT NULL COMMENT '设置键',
    setting_value VARCHAR(512) DEFAULT '' COMMENT '设置值',
    remark        VARCHAR(255) DEFAULT '' COMMENT '说明',
    create_time   DATETIME     DEFAULT CURRENT_TIMESTAMP,
    update_time   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (setting_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件/技能分发设置（源地址/存储路径）';

-- 默认值只在键缺失时写入；已存在的键保留运营在管控端设置的值。
INSERT IGNORE INTO tbl_plugin_setting (setting_key, setting_value, remark) VALUES
    ('plugin.source-base-url', 'https://registry.npmjs.org', '插件/技能共用的源 registry 基址（npm registry 风格取包）'),
    ('plugin.storage-path', './data/plugins', '插件/技能共用的本地存储根目录（按 capType 分层）');

-- ---------------------------------------------------------------------------
-- tbl_plugin_package：插件包本地存储元数据（文件落盘路径 + SHA-256）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tbl_plugin_package (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    cap_code     VARCHAR(128) NOT NULL,
    version      VARCHAR(64)  NOT NULL,
    file_name    VARCHAR(255) NOT NULL,
    storage_path VARCHAR(512) NOT NULL,
    size_bytes   BIGINT       DEFAULT 0,
    checksum     VARCHAR(128) DEFAULT '' COMMENT 'SHA-256',
    source_type  VARCHAR(32)  DEFAULT 'upload' COMMENT 'upload/mirror',
    create_time  DATETIME     DEFAULT CURRENT_TIMESTAMP,
    update_time  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_cap_ver (cap_code, version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件包本地存储元数据';
