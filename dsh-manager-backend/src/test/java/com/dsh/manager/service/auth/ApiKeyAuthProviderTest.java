package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.exception.AuthException;
import com.dsh.manager.service.cache.AuthCacheService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * API_KEY 鉴权测试：正/负缓存、映射校验、鉴权失败 40101。
 */
@ExtendWith(MockitoExtension.class)
class ApiKeyAuthProviderTest {

    @Mock
    private SecurityAuthProperties authProperties;
    @Mock
    private AuthCacheService authCacheService;
    @Mock
    private HttpServletRequest request;

    private ApiKeyAuthProvider provider;

    @BeforeEach
    void setUp() {
        provider = new ApiKeyAuthProvider(authProperties, authCacheService);
    }

    @Test
    void authenticate_缺请求头_抛AuthException() {
        when(request.getHeader("X-Api-Key")).thenReturn(null);
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_未配置映射_抛异常并写负缓存() {
        when(request.getHeader("X-Api-Key")).thenReturn("ak-1");
        when(authCacheService.get("ak-1")).thenReturn(null);
        when(authProperties.getApiKeys()).thenReturn(Map.of());
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
        verify(authCacheService).putNegative("ak-1");
    }

    @Test
    void authenticate_无效key_抛异常并写负缓存() {
        when(request.getHeader("X-Api-Key")).thenReturn("ak-invalid");
        when(authCacheService.get("ak-invalid")).thenReturn(null);
        when(authProperties.getApiKeys()).thenReturn(Map.of("ak-1", "client-001"));
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
        verify(authCacheService).putNegative("ak-invalid");
    }

    @Test
    void authenticate_有效key_返回clientId并写正缓存() {
        when(request.getHeader("X-Api-Key")).thenReturn("ak-1");
        when(authCacheService.get("ak-1")).thenReturn(null);
        when(authProperties.getApiKeys()).thenReturn(Map.of("ak-1", "client-001"));
        AuthContext ctx = provider.authenticate(request);
        assertThat(ctx.getClientId()).isEqualTo("client-001");
        verify(authCacheService).put("ak-1", "client-001");
    }

    @Test
    void authenticate_命中正缓存_免查映射() {
        when(request.getHeader("X-Api-Key")).thenReturn("ak-1");
        when(authCacheService.get("ak-1")).thenReturn(AuthCacheService.AuthCacheEntry.valid("client-001"));
        AuthContext ctx = provider.authenticate(request);
        assertThat(ctx.getClientId()).isEqualTo("client-001");
    }

    @Test
    void authenticate_命中负缓存_直接拒绝() {
        when(request.getHeader("X-Api-Key")).thenReturn("ak-bad");
        when(authCacheService.get("ak-bad")).thenReturn(AuthCacheService.AuthCacheEntry.invalid());
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }
}
