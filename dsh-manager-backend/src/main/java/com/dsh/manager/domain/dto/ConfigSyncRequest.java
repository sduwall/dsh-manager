package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 配置同步上传请求。
 *
 * <p>所有字段均为客户端加密产物的承载，服务端原样落库、不解密、不做语义校验。
 * 越权防护在 {@code GET} 侧通过 deviceId 匹配实现（仅本机可拉取）。
 */
@Data
public class ConfigSyncRequest {

    @NotBlank(message = "clientId 不能为空")
    @Size(max = 64, message = "clientId 长度超限")
    private String clientId;

    @NotBlank(message = "deviceId 不能为空")
    @Size(max = 128, message = "deviceId 长度超限")
    private String deviceId;

    @NotBlank(message = "algorithm 不能为空")
    @Size(max = 32, message = "algorithm 长度超限")
    private String algorithm;

    @NotBlank(message = "nonce 不能为空")
    @Size(max = 256, message = "nonce 长度超限")
    private String nonce;

    @NotBlank(message = "cipherText 不能为空")
    @Size(max = 5_000_000, message = "cipherText 长度超限")
    private String cipherText;

    @NotBlank(message = "version 不能为空")
    @Size(max = 16, message = "version 长度超限")
    private String version;
}
