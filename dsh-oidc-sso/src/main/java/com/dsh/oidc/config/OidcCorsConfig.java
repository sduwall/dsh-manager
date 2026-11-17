package com.dsh.oidc.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 让浏览器端 RP（管控端 SPA）可以直连标准端点换取令牌。
 *
 * <p>只开放机器可读的标准端点：{@code /token}、{@code /userinfo}、{@code /jwks}、
 * discovery 与 {@code /end_session}。{@code /authorize} 是浏览器整页导航，
 * 不需要 CORS，也不在这里开放，避免把登录页当成可被任意站点嵌入的接口。
 *
 * <p>这是 public client（PKCE，无 client_secret），因此 {@code allowCredentials=false}：
 * SSO 会话 Cookie 只在 IdP 自己的导航中生效，不会被跨站 AJAX 携带。
 *
 * <p>唯一例外是 {@code /session/status}：它要回答「这台浏览器当前登录成谁」，
 * 必须读到 SSO 会话 Cookie，所以单独开一条 {@code allowCredentials=true} 的映射，
 * 让浏览器把 Cookie 带上。该端点只返回用户名/显示名，不返回任何令牌。
 */
@Configuration
public class OidcCorsConfig implements WebMvcConfigurer {

    private static final String[] MACHINE_ENDPOINTS = {
            "/token", "/userinfo", "/jwks", "/end_session", "/.well-known/**"};

    /** 需要读取 SSO 会话 Cookie 的端点，必须允许携带凭据。 */
    private static final String SESSION_STATUS_ENDPOINT = "/session/status";

    private final OidcProperties properties;

    public OidcCorsConfig(OidcProperties properties) {
        this.properties = properties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] origins = properties.getAllowedOrigins() == null
                ? new String[0]
                : java.util.Arrays.stream(properties.getAllowedOrigins().split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
        if (origins.length == 0) {
            return;
        }
        for (String path : MACHINE_ENDPOINTS) {
            registry.addMapping(path)
                    .allowedOrigins(origins)
                    .allowedMethods("GET", "POST", "OPTIONS")
                    .allowedHeaders("Authorization", "Content-Type")
                    .exposedHeaders("Cache-Control", "WWW-Authenticate")
                    .allowCredentials(false)
                    .maxAge(3600);
        }
        // 会话状态端点要读 SSO 会话 Cookie，必须带凭据；白名单与其它端点同一份，
        // allowedOrigins 不能是 "*"（Spring 在 allowCredentials=true 时会直接报错）。
        registry.addMapping(SESSION_STATUS_ENDPOINT)
                .allowedOrigins(origins)
                .allowedMethods("GET", "OPTIONS")
                .allowedHeaders("Content-Type")
                .exposedHeaders("Cache-Control")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
