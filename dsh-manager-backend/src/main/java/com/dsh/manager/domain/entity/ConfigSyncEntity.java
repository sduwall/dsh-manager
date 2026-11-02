package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端配置云同步实体（对应 {@code tbl_config_sync}）。
 *
 * <p>零信任设计：服务端只存储客户端上传的<strong>密文</strong>，不持有密钥、不解密。
 * 同一 {@code (client_id, device_id)} 仅保留最近一份（唯一键 upsert）。
 */
@Data
@TableName("tbl_config_sync")
public class ConfigSyncEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("client_id")
    private String clientId;

    @TableField("device_id")
    private String deviceId;

    /** 加密算法标识，如 AES-256-GCM（由客户端声明，服务端不解密、不校验） */
    @TableField("algorithm")
    private String algorithm;

    /** 随机数/IV（base64 或 hex 字符串，由客户端生成） */
    @TableField("nonce")
    private String nonce;

    /** 密文（base64），服务端只存储、不解密 */
    @TableField("cipher_text")
    private String cipherText;

    /** 配置 schema 版本，用于客户端兼容判断 */
    @TableField("version")
    private String version;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @TableField("create_time")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @TableField("update_time")
    private LocalDateTime updateTime;
}
