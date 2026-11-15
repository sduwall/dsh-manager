package com.dsh.manager.service.auth;

import com.dsh.manager.config.OidcResourceProperties;
import com.dsh.manager.exception.AuthException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 标准 OIDC access_token 本地验签（RS256 + JWKS），零新增外部依赖。
 *
 * <p>校验顺序刻意先验签、再读 claims，避免把未签名内容当可信输入。
 * 严格校验 alg=RS256、iss、aud、exp、nbf、sub；不解析 IdP 私有 claim，
 * 也不访问 IdP 的用户库，因此替换任意兼容 OIDC 的 IdP 都不需要改这里。
 */
@Component
public class OidcTokenVerifier {

    private final OidcResourceProperties properties;
    private final OidcMetadata metadata;
    private final OidcJwksCache jwks;
    private final ObjectMapper mapper;

    public OidcTokenVerifier(OidcResourceProperties properties, OidcMetadata metadata,
                            OidcJwksCache jwks, ObjectMapper mapper) {
        this.properties = properties;
        this.metadata = metadata;
        this.jwks = jwks;
        this.mapper = mapper;
    }

    public OidcPrincipal verify(String token) {
        if (token == null || token.isBlank()) {
            throw new AuthException("access_token 不能为空");
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            throw new AuthException("access_token 不是合法的 JWT");
        }
        try {
            JsonNode header = mapper.readTree(decode(parts[0]));
            if (!"RS256".equals(header.path("alg").asText())) {
                throw new AuthException("不支持的 JWT 签名算法（仅接受 RS256）");
            }
            if (header.path("typ").isTextual() && !"JWT".equalsIgnoreCase(header.path("typ").asText())) {
                throw new AuthException("不支持的 JWT 类型");
            }
            String kid = header.path("kid").asText("");
            PublicKey key = jwks.publicKey(kid);

            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!verifier.verify(decode(parts[2]))) {
                throw new AuthException("access_token 签名校验失败");
            }

            JsonNode claims = mapper.readTree(decode(parts[1]));
            long now = System.currentTimeMillis() / 1000L;
            long skew = Math.max(0, properties.getClockSkewSeconds());
            if (!metadata.issuer().equals(claims.path("iss").asText(""))) {
                throw new AuthException("access_token 的 iss 与配置 issuer 不一致");
            }
            if (!audienceMatches(claims.path("aud"))) {
                throw new AuthException("access_token 的 aud 不包含 " + properties.getAudience());
            }
            long exp = claims.path("exp").asLong(0);
            if (exp <= 0 || exp + skew < now) {
                throw new AuthException("access_token 已过期，请重新登录或刷新令牌");
            }
            if (claims.has("nbf") && claims.path("nbf").asLong(0) - skew > now) {
                throw new AuthException("access_token 尚未生效");
            }
            String sub = claims.path("sub").asText("");
            if (sub.isBlank()) {
                throw new AuthException("access_token 缺少 sub");
            }
            String username = claims.path("preferred_username").asText("");
            String name = claims.path("name").asText("");
            // RBAC claim 由 IdP 签发（roles 仅供展示，permissions 才是鉴权依据）。
            // 旧 token 没有这两个字段时退化为空集合，等价于只保留最小自助权限，不会误放行。
            List<String> roles = readStringArray(claims.path("roles"));
            List<String> permissions = readStringArray(claims.path("permissions"));
            return new OidcPrincipal(sub, username, name.isBlank() ? username : name,
                    claims.path("email").asText(""), claims.path("client_id").asText(""),
                    claims.path("scope").asText(""), exp, roles, permissions);
        } catch (AuthException e) {
            throw e;
        } catch (Exception e) {
            throw new AuthException("access_token 解析失败：" + e.getMessage());
        }
    }

    /** 读取字符串数组 claim；非数组、非文本项一律忽略，避免恶意结构影响判定。 */
    private static List<String> readStringArray(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (item.isTextual() && !item.asText().isBlank()) {
                values.add(item.asText());
            }
        }
        return values;
    }

    /** aud 既可以是字符串也可以是数组（OIDC 规范两者都允许）。 */
    private boolean audienceMatches(JsonNode aud) {
        if (aud.isArray()) {
            for (JsonNode item : aud) {
                if (properties.getAudience().equals(item.asText(""))) {
                    return true;
                }
            }
            return false;
        }
        return properties.getAudience().equals(aud.asText(""));
    }

    private static byte[] decode(String part) {
        try {
            return Base64.getUrlDecoder().decode(part);
        } catch (IllegalArgumentException e) {
            throw new AuthException("access_token 含非法 Base64URL 片段");
        }
    }
}
