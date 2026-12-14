package com.dsh.oidc.web;

import com.dsh.oidc.config.OidcProperties;
import com.dsh.oidc.config.OidcTtlProvider;
import com.dsh.oidc.store.KeyManager;
import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.support.JwtSigner;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** 端点共用的客户端校验、令牌签发与验签逻辑。 */
@Component
public class OidcSupport {

    private final OidcProperties properties;
    private final OidcRepository repository;
    private final KeyManager keyManager;
    private final OidcTtlProvider ttl;
    private final JwtSigner signer = new JwtSigner();

    public OidcSupport(OidcProperties properties, OidcRepository repository, KeyManager keyManager,
                       OidcTtlProvider ttl) {
        this.properties = properties;
        this.repository = repository;
        this.keyManager = keyManager;
        this.ttl = ttl;
    }

    public OidcProperties properties() {
        return properties;
    }

    /** 授权码有效期走运行时配置（DB 优先、yml 兜底），供密码直登等非浏览器入口复用。 */
    public long codeTtl() {
        return ttl.getCodeTtl();
    }

    public OidcRepository repository() {
        return repository;
    }

    public OidcRepository.SsoClient validateClient(String clientId) {
        if (clientId == null || clientId.isBlank()) {
            throw OidcException.invalidClient("缺少 client_id");
        }
        return repository.findClient(clientId)
                .orElseThrow(() -> OidcException.invalidClient("未注册的 client_id"));
    }

    /** 是否管控端 client：只有这些客户端允许「管控端专属角色」的账号登录。 */
    public boolean isConsoleClient(String clientId) {
        return properties.contains(properties.getConsoleClientIds(), clientId);
    }

    /**
     * 客户端登录准入（按 sub 查库）：持有管控端专属角色的账号不得登录非管控端 client。
     * 这是账号准入策略，不是接口鉴权——接口鉴权只看资源服务里的 permissions claim。
     */
    public void assertClientLoginAllowed(String clientId, String sub) {
        assertClientLoginAllowed(clientId, repository.listRolesBySub(sub));
    }

    /** 依据已加载的角色列表判定，供 issueTokens 复用，避免重复查库。 */
    public void assertClientLoginAllowed(String clientId, List<String> roles) {
        if (isConsoleClient(clientId) || roles == null) {
            return;
        }
        for (String role : roles) {
            if (properties.contains(properties.getConsoleOnlyRoles(), role)) {
                throw new OidcException("access_denied", "管理员账号仅允许在管控端登录", 403);
            }
        }
    }

    /** redirect_uri 必须与注册值精确相等，不接受前缀匹配或子串匹配，防止开放重定向。 */
    public boolean redirectAllowed(OidcRepository.SsoClient client, String redirectUri) {
        if (redirectUri == null || redirectUri.isBlank() || client.redirectUris() == null) {
            return false;
        }
        for (String entry : client.redirectUris().split(",")) {
            String allowed = entry.trim();
            if (redirectUri.equals(allowed)) {
                return true;
            }
            // RFC 8252：原生应用可监听随机回环端口，注册值用 {port} 占位，只放行数字端口
            int marker = allowed.indexOf("{port}");
            if (marker >= 0) {
                String regex = Pattern.quote(allowed.substring(0, marker))
                        + "\\d{1,5}"
                        + Pattern.quote(allowed.substring(marker + "{port}".length()));
                if (Pattern.matches(regex, redirectUri)) {
                    return true;
                }
            }
        }
        return false;
    }

    public void requireRedirect(OidcRepository.SsoClient client, String redirectUri) {
        if (!redirectAllowed(client, redirectUri)) {
            throw OidcException.invalidRequest("redirect_uri 未注册");
        }
    }

    public boolean constantEquals(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        return MessageDigest.isEqual(left.getBytes(StandardCharsets.UTF_8),
                right.getBytes(StandardCharsets.UTF_8));
    }

    public Map<String, Object> verifyAccessToken(String jwt) throws Exception {
        return signer.verify(jwt, keyManager.publicKey(signer.kid(jwt)),
                properties.getIssuer(), properties.getAudience());
    }

    /** 签发 ID Token / Access Token / Refresh Token；refresh token 为不透明随机串，仅存哈希。 */
    public Map<String, Object> issueTokens(OidcRepository.SsoUser user, String clientId,
                                           String scope, String nonce, long authTime) throws Exception {
        long now = JwtSigner.nowSeconds();
        JwtSigner.SigningKey key = keyManager.active();
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "RS256");
        header.put("typ", "JWT");
        header.put("kid", key.kid());

        // 每次签发（含 refresh 轮换）都从目录重读角色/权限，保证授权变更在下一个 token 生效。
        List<String> roles = repository.listRolesBySub(user.sub());
        // 兜底：无论 authorization_code 还是 refresh_token，管控端专属角色的账号
        // 都不能给非管控端 client 签发令牌（正常流程在 /authorize 已被拦下）。
        assertClientLoginAllowed(clientId, roles);
        List<String> permissions = repository.listPermissionsBySubWithMenus(user.sub());

        Map<String, Object> idClaims = identityClaims(user, clientId, now, authTime, roles, permissions);
        idClaims.put("exp", now + ttl.getIdTokenTtl());
        if (nonce != null && !nonce.isBlank()) {
            idClaims.put("nonce", nonce);
        }
        String idToken = signer.sign(header, idClaims, key.privateKey());

        Map<String, Object> accessClaims = identityClaims(user, null, now, authTime, roles, permissions);
        accessClaims.put("aud", properties.getAudience());
        accessClaims.put("exp", now + ttl.getAccessTokenTtl());
        accessClaims.put("client_id", clientId);
        accessClaims.put("scope", scope == null ? "openid" : scope);
        String accessToken = signer.sign(header, accessClaims, key.privateKey());

        String refreshToken = JwtSigner.randomToken(32);
        repository.insertRefresh(new OidcRepository.RefreshRecord(
                JwtSigner.sha256Hex(refreshToken), user.sub(), clientId,
                scope == null ? "openid" : scope, now + ttl.getRefreshTokenTtl(), false));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("access_token", accessToken);
        body.put("token_type", "Bearer");
        body.put("expires_in", ttl.getAccessTokenTtl());
        body.put("refresh_token", refreshToken);
        body.put("id_token", idToken);
        body.put("scope", scope == null ? "openid" : scope);
        return body;
    }

    private Map<String, Object> identityClaims(OidcRepository.SsoUser user, String audience,
                                               long now, long authTime,
                                               List<String> roles, List<String> permissions) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", properties.getIssuer());
        claims.put("sub", user.sub());
        if (audience != null) {
            claims.put("aud", audience);
        }
        claims.put("iat", now);
        claims.put("auth_time", authTime);
        // 标准 OIDC 没有规定授权 claim 命名，这里对齐 Keycloak realm_access.roles 的扁平做法：
        // roles 供展示，permissions 是资源服务做鉴权的唯一依据（不硬编码角色名）。
        claims.put("roles", roles);
        claims.put("permissions", permissions);
        claims.put("preferred_username", user.username());
        claims.put("name", user.name() == null || user.name().isBlank() ? user.username() : user.name());
        if (user.email() != null && !user.email().isBlank()) {
            claims.put("email", user.email());
        }
        return claims;
    }

    public static String appendQuery(String base, Map<String, String> params) {
        StringBuilder url = new StringBuilder(base);
        boolean first = !base.contains("?");
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            url.append(first ? '?' : '&');
            first = false;
            url.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
        }
        return url.toString();
    }

    public static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public static String html(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    public static String[] scopesOf(String scope) {
        if (scope == null || scope.isBlank()) {
            return new String[0];
        }
        return Arrays.stream(scope.split(" ")).filter(item -> !item.isBlank()).toArray(String[]::new);
    }
}
