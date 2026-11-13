package com.dsh.manager.service.auth;

import com.dsh.manager.config.OidcResourceProperties;
import com.dsh.manager.exception.AuthException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * 资源服务验签单测：本地 RS256 + 标准 claims，不启动任何服务、不连 IdP。
 *
 * <p>用 JDK 现场生成 RSA 密钥对模拟 IdP 签名，覆盖「可替换」的核心保证：
 * 只要 IdP 按标准签发 RS256 JWT 并提供 JWKS，本资源服务就能验证。
 */
@ExtendWith(MockitoExtension.class)
class OidcTokenVerifierTest {

    private static final String KID = "test-kid-1";

    private final ObjectMapper mapper = new ObjectMapper();

    @Mock
    private OidcJwksCache jwks;

    private OidcResourceProperties properties;
    private OidcTokenVerifier verifier;
    private KeyPair keyPair;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keyPair = generator.generateKeyPair();
        properties = new OidcResourceProperties();
        OidcMetadata metadata = new OidcMetadata(properties, null, mapper);
        lenient().when(jwks.publicKey(KID)).thenReturn(keyPair.getPublic());
        verifier = new OidcTokenVerifier(properties, metadata, jwks, mapper);
    }

    @Test
    void verify_合法令牌_解析真实用户() throws Exception {
        OidcPrincipal principal = verifier.verify(sign(validClaims()));
        assertThat(principal.sub()).isEqualTo("u-001");
        assertThat(principal.username()).isEqualTo("alice");
        assertThat(principal.displayName()).isEqualTo("张三");
        assertThat(principal.email()).isEqualTo("alice@example.com");
        assertThat(principal.clientId()).isEqualTo("wall-harness-desk");
        assertThat(principal.operatorName()).isEqualTo("张三");
    }

    @Test
    void verify_aud为数组且包含目标受众_通过() throws Exception {
        Map<String, Object> claims = validClaims();
        claims.put("aud", List.of("another-api", properties.getAudience()));
        assertThat(verifier.verify(sign(claims)).sub()).isEqualTo("u-001");
    }

    @Test
    void verify_篡改payload_拒绝() throws Exception {
        String jwt = sign(validClaims());
        String[] parts = jwt.split("\\.", -1);
        Map<String, Object> tampered = validClaims();
        tampered.put("sub", "attacker");
        String forged = parts[0] + "." + encode(mapper.writeValueAsBytes(tampered)) + "." + parts[2];
        assertThatThrownBy(() -> verifier.verify(forged))
                .isInstanceOf(AuthException.class).hasMessageContaining("签名校验失败");
    }

    @Test
    void verify_过期令牌_拒绝() throws Exception {
        Map<String, Object> claims = validClaims();
        claims.put("exp", System.currentTimeMillis() / 1000 - 3600);
        assertThatThrownBy(() -> verifier.verify(sign(claims)))
                .isInstanceOf(AuthException.class).hasMessageContaining("过期");
    }

    @Test
    void verify_issuer不匹配_拒绝() throws Exception {
        Map<String, Object> claims = validClaims();
        claims.put("iss", "https://evil.example.com");
        assertThatThrownBy(() -> verifier.verify(sign(claims)))
                .isInstanceOf(AuthException.class).hasMessageContaining("iss");
    }

    @Test
    void verify_audience不匹配_拒绝() throws Exception {
        Map<String, Object> claims = validClaims();
        claims.put("aud", "some-other-api");
        assertThatThrownBy(() -> verifier.verify(sign(claims)))
                .isInstanceOf(AuthException.class).hasMessageContaining("aud");
    }

    @Test
    void verify_缺少sub_拒绝() throws Exception {
        Map<String, Object> claims = validClaims();
        claims.remove("sub");
        assertThatThrownBy(() -> verifier.verify(sign(claims)))
                .isInstanceOf(AuthException.class).hasMessageContaining("sub");
    }

    @Test
    void verify_alg非RS256_拒绝() throws Exception {
        Map<String, Object> header = header();
        header.put("alg", "none");
        String payload = encode(mapper.writeValueAsBytes(validClaims()));
        String jwt = encode(mapper.writeValueAsBytes(header)) + "." + payload + ".";
        assertThatThrownBy(() -> verifier.verify(jwt))
                .isInstanceOf(AuthException.class).hasMessageContaining("RS256");
    }

    @Test
    void verify_未知kid_拒绝() throws Exception {
        when(jwks.publicKey("unknown-kid")).thenThrow(new AuthException("JWKS 中找不到签名密钥"));
        Map<String, Object> header = header();
        header.put("kid", "unknown-kid");
        String payload = encode(mapper.writeValueAsBytes(validClaims()));
        String jwt = encode(mapper.writeValueAsBytes(header)) + "." + payload + ".AAAA";
        assertThatThrownBy(() -> verifier.verify(jwt))
                .isInstanceOf(AuthException.class).hasMessageContaining("JWKS");
    }

    private Map<String, Object> validClaims() {
        long now = System.currentTimeMillis() / 1000;
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", properties.getIssuer());
        claims.put("aud", properties.getAudience());
        claims.put("sub", "u-001");
        claims.put("iat", now);
        claims.put("exp", now + 600);
        claims.put("preferred_username", "alice");
        claims.put("name", "张三");
        claims.put("email", "alice@example.com");
        claims.put("client_id", "wall-harness-desk");
        claims.put("scope", "openid profile email");
        return claims;
    }

    private Map<String, Object> header() {
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "RS256");
        header.put("typ", "JWT");
        header.put("kid", KID);
        return header;
    }

    private String sign(Map<String, Object> claims) throws Exception {
        String head = encode(mapper.writeValueAsBytes(header()));
        String payload = encode(mapper.writeValueAsBytes(claims));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(keyPair.getPrivate());
        signature.update((head + "." + payload).getBytes(StandardCharsets.US_ASCII));
        return head + "." + payload + "." + encode(signature.sign());
    }

    private static String encode(byte[] data) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
    }
}
