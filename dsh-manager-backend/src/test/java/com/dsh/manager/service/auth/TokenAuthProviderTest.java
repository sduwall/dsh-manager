package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.exception.AuthException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * TOKEN 鉴权骨架测试：HS256 验签、有效期、iss 校验。
 */
@ExtendWith(MockitoExtension.class)
class TokenAuthProviderTest {

    private static final String SECRET = "test-secret-key";

    @Mock
    private SecurityAuthProperties authProperties;
    @Mock
    private HttpServletRequest request;

    private TokenAuthProvider provider;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        provider = new TokenAuthProvider(authProperties, objectMapper);
    }

    /** 生成 HS256 JWT（与 provider 相同算法，用于正向测试）。 */
    private String jwt(Map<String, Object> payload) throws Exception {
        String header = base64Url("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String body = base64Url(objectMapper.writeValueAsBytes(payload));
        String signingInput = header + "." + body;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return signingInput + "." + base64Url(mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8)));
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private Map<String, Object> validPayload() {
        long now = System.currentTimeMillis() / 1000;
        return Map.of("clientId", "client-001", "iss", "dsh-manager", "exp", now + 3600);
    }

    @Test
    void authenticate_缺Authorization头_抛AuthException() {
        when(request.getHeader("Authorization")).thenReturn(null);
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_非Bearer前缀_抛AuthException() {
        when(request.getHeader("Authorization")).thenReturn("Basic abc");
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_非三段式_抛AuthException() {
        when(request.getHeader("Authorization")).thenReturn("Bearer abc.def");
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_签名错误_抛AuthException() throws Exception {
        when(authProperties.getTokenSecret()).thenReturn(SECRET);
        String token = jwt(validPayload());
        // 篡改 payload 使签名失配
        String tampered = token.substring(0, token.length() - 3) + "xyz";
        when(request.getHeader("Authorization")).thenReturn("Bearer " + tampered);
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_token已过期_抛AuthException() throws Exception {
        when(authProperties.getTokenSecret()).thenReturn(SECRET);
        long past = System.currentTimeMillis() / 1000 - 3600;
        String token = jwt(Map.of("clientId", "client-001", "iss", "dsh-manager", "exp", past));
        when(request.getHeader("Authorization")).thenReturn("Bearer " + token);
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_iss不匹配_抛AuthException() throws Exception {
        when(authProperties.getTokenSecret()).thenReturn(SECRET);
        long now = System.currentTimeMillis() / 1000;
        String token = jwt(Map.of("clientId", "client-001", "iss", "other", "exp", now + 3600));
        when(request.getHeader("Authorization")).thenReturn("Bearer " + token);
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_有效token_返回clientId() throws Exception {
        when(authProperties.getTokenSecret()).thenReturn(SECRET);
        when(authProperties.getTokenIssuer()).thenReturn("dsh-manager");
        String token = jwt(validPayload());
        when(request.getHeader("Authorization")).thenReturn("Bearer " + token);
        AuthContext ctx = provider.authenticate(request);
        assertThat(ctx.getClientId()).isEqualTo("client-001");
    }
}
