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

    /** 鉴权方式：TOKEN（默认，固定共享 token）/ API_KEY（保留兼容） */
    private AuthMode mode = AuthMode.TOKEN;

    /**
     * API Key 与 clientId 绑定映射（**默认不配置**）。
     * <p>仅当启用 API_KEY 兼容鉴权通道（{@code mode=API_KEY}）时配置；
     * 默认 TOKEN 鉴权下不使用，apiKey 仅为上报信息字段（落库审计）。
     * <p>配置示例：{@code api-keys: { "ak-xxx": "clientId-001" }}
     */
    private Map<String, String> apiKeys;

    /** 共享鉴权 Token（固定静态值，所有客户端共用，请求头 {@code Authorization: Bearer <token>}） */
    private String token = "dsh-manager-token-2026";

    /** TOKEN 校验 HMAC-SHA256 密钥（二期 JWT 签发系统对接用，本期固定 token 校验不使用）。 */
    private String tokenSecret = "dsh-manager-token-secret-change-me";

    /** TOKEN 发行方（二期 JWT 校验 iss 声明用）。 */
    private String tokenIssuer = "dsh-manager";

    /** 管控台登录用户名（写死，用于前端登录换取共享 token） */
    private String username = "admin";

    /** 管控台登录密码（写死，生产务必修改） */
    private String password = "Admin2026";
}
