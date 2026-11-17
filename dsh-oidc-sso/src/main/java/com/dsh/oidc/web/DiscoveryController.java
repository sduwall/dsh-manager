package com.dsh.oidc.web;

import com.dsh.oidc.config.OidcProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** OIDC Discovery：消费方唯一需要知道的地址，替换实现时只需改 issuer 配置。 */
@RestController
public class DiscoveryController {

    private final OidcProperties properties;

    public DiscoveryController(OidcProperties properties) {
        this.properties = properties;
    }

    @GetMapping("/.well-known/openid-configuration")
    public Map<String, Object> discovery() {
        String issuer = properties.getIssuer();
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("issuer", issuer);
        document.put("authorization_endpoint", issuer + "/authorize");
        document.put("token_endpoint", issuer + "/token");
        document.put("userinfo_endpoint", issuer + "/userinfo");
        document.put("jwks_uri", issuer + "/jwks");
        document.put("end_session_endpoint", issuer + "/end_session");
        // 本服务扩展（非 OIDC 标准）：供 RP 在登录页显示「当前浏览器已登录成谁」。
        document.put("session_status_endpoint", issuer + "/session/status");
        document.put("response_types_supported", List.of("code"));
        document.put("response_modes_supported", List.of("query"));
        document.put("subject_types_supported", List.of("public"));
        document.put("id_token_signing_alg_values_supported", List.of("RS256"));
        document.put("scopes_supported", List.of("openid", "profile", "email"));
        document.put("token_endpoint_auth_methods_supported", List.of("none"));
        document.put("grant_types_supported", List.of("authorization_code", "refresh_token"));
        document.put("code_challenge_methods_supported", List.of("S256"));
        document.put("claims_supported", List.of(
                "sub", "iss", "aud", "exp", "iat", "auth_time", "nonce",
                "name", "preferred_username", "email"));
        return document;
    }
}
