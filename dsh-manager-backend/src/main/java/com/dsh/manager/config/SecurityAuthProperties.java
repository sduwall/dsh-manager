package com.dsh.manager.config;

import com.dsh.manager.domain.enums.AuthMode;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

/**
 * 鉴权配置（{@code security.auth.*}）。
 *
 * <p>对应需求第 9 节；切换鉴权方式只需改配置，不改动业务上报逻辑。
 * {@code api-keys} 为一期内存映射占位（API Key → clientId），后续可替换为 DB 表。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "security.auth")
public class SecurityAuthProperties {

    /** 鉴权方式：API_KEY（一期默认）/ TOKEN（二期）。 */
    private AuthMode mode = AuthMode.API_KEY;

    /**
     * API Key 与 clientId 绑定映射（一期内存占位）。
     * <p>配置示例：{@code api-keys: { "ak-xxx": "clientId-001" }}
     */
    private Map<String, String> apiKeys;

    /** TOKEN 校验 HMAC-SHA256 密钥（二期签发系统对接；本期骨架校验用，生产务必替换）。 */
    private String tokenSecret = "dsh-manager-token-secret-change-me";

    /** TOKEN 发行方（校验 iss 声明，二期对接用户中心后按实际配置）。 */
    private String tokenIssuer = "dsh-manager";

    /** 管控台登录用户名（写死，用于前端登录换取 API Key） */
    private String username = "admin";

    /** 管控台登录密码（写死，生产务必修改） */
    private String password = "Admin2026";
}
