-- 客户端配置云同步表（C1）：仅存密文，服务端不解密。
-- 按 (client_id, device_id) 唯一键，保证每设备仅保留最近一份。
-- 在 dsh-manager 业务库中执行（与 tbl_client_session_report 等同库）。

CREATE TABLE IF NOT EXISTS tbl_config_sync (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    client_id     VARCHAR(64)   NOT NULL,
    device_id     VARCHAR(128)  NOT NULL,
    algorithm     VARCHAR(32)   NOT NULL,
    nonce         VARCHAR(256)  NOT NULL,
    cipher_text   MEDIUMTEXT    NOT NULL,
    version       VARCHAR(16)   NOT NULL,
    create_time   DATETIME      NOT NULL,
    update_time   DATETIME      NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_client_device (client_id, device_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '客户端配置云同步（仅存密文，服务端不解密）';
