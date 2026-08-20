package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.domain.enums.AuthMode;
import com.dsh.manager.exception.AuthException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * TOKEN 鉴权提供者（二期骨架）。
 *
 * <p>从 {@code Authorization: Bearer <token>} 取值，按 HS256 校验签名与有效期（exp/iss）。
 * 签发/用户中心对接在二期补齐，本期仅实现校验骨架与配置切换能力
 * （{@code security.auth.mode=TOKEN} 时启用，API_KEY 通道旁路）。
 * 基于 JDK 内置 HMAC-SHA256 实现，不引入额外 JWT 依赖。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TokenAuthProvider implements AuthProvider {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String HS256 = "HmacSHA256";

    private final SecurityAuthProperties authProperties;
    private final ObjectMapper objectMapper;

    @Override
    public AuthMode supports() {
        return AuthMode.TOKEN;
    }

    @Override
    public AuthContext authenticate(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            throw new AuthException("缺失请求头 Authorization: Bearer <token>");
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new AuthException("token 不能为空");
        }

        try {
            JsonNode payload = verify(token);
            String clientId = textValue(payload, "clientId", "sub");
            if (clientId == null || clientId.isBlank()) {
                throw new AuthException("token 缺少 clientId/sub 声明");
            }
            String tenantId = textValue(payload, "tenantId");
            return new AuthContext(clientId, tenantId);
        } catch (AuthException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[Auth] token 校验异常: {}", e.getMessage());
            throw new AuthException("token 校验失败");
        }
    }

    /**
     * JWT HS256 校验：三段式 base64url、签名比对、exp/iss 校验。
     *
     * @return 解析后的 payload JSON 节点
     */
    private JsonNode verify(String token) throws Exception {
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new AuthException("token 格式非法（需 JWT 三段式）");
        }
        String headerAndPayload = parts[0] + "." + parts[1];
        String expected = base64Url(hmacSha256(authProperties.getTokenSecret(), headerAndPayload));
        // 常量时间比对防时序攻击
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), parts[2].getBytes(StandardCharsets.UTF_8))) {
            throw new AuthException("token 签名校验失败");
        }

        JsonNode payload = objectMapper.readTree(base64UrlDecode(parts[1]));
        // 有效期校验
        long nowSec = System.currentTimeMillis() / 1000;
        if (payload.has("exp")) {
            long exp = payload.get("exp").asLong();
            if (nowSec >= exp) {
                throw new AuthException("token 已过期");
            }
        } else {
            throw new AuthException("token 缺少 exp 声明");
        }
        // 发行方校验
        String iss = textValue(payload, "iss");
        if (iss != null && !iss.equals(authProperties.getTokenIssuer())) {
            throw new AuthException("token 发行方不匹配");
        }
        return payload;
    }

    private String textValue(JsonNode node, String... names) {
        for (String name : names) {
            if (node.has(name) && !node.get(name).isNull()) {
                return node.get(name).asText();
            }
        }
        return null;
    }

    private static byte[] hmacSha256(String secret, String data) throws Exception {
        Mac mac = Mac.getInstance(HS256);
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HS256));
        return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] base64UrlDecode(String data) {
        return Base64.getUrlDecoder().decode(data);
    }
}
