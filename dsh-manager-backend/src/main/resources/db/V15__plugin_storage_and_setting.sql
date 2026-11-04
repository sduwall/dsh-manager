-- C3 插件分发中枢：本地存储 + 设置表。
-- 配套后端：PluginSetting / PluginPackage 实体、PluginService、PluginController（/api/v1/plugin）。
-- 仅用于本地端到端联调（spring.sql.init mode=always），幂等（IF NOT EXISTS + ON DUPLICATE KEY UPDATE）。

CREATE TABLE IF NOT EXISTS tbl_plugin_setting (
    setting_key   VARCHAR(64)  NOT NULL COMMENT '设置键',
    setting_value VARCHAR(512) DEFAULT '' COMMENT '设置值',
    remark        VARCHAR(255) DEFAULT '' COMMENT '说明',
    create_time   DATETIME     DEFAULT CURRENT_TIMESTAMP,
    update_time   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (setting_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='插件分发设置（源地址/存储路径）';

INSERT INTO tbl_plugin_setting (setting_key, setting_value, remark) VALUES
    ('plugin.source-base-url', 'https://registry.npmjs.org', '插件源 registry 基址（npm registry 风格取包）'),
    ('plugin.storage-path', './data/plugins', '插件本地存储根目录')
ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value), remark = VALUES(remark);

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

-- 说明：tbl_plugin_catalog.install_method 为 VARCHAR，server 取值由代码写入，无需改表结构。
