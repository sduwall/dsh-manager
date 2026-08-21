package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.exception.AuthException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * TOKEN 鉴权测试：固定共享 token 校验（Authorization: Bearer）。
 */
@ExtendWith(MockitoExtension.class)
class TokenAuthProviderTest {

    private static final String SHARED_TOKEN = "dsh-manager-token-2026";

    @Mock
    private SecurityAuthProperties authProperties;
    @Mock
    private HttpServletRequest request;

    private TokenAuthProvider provider;

    @BeforeEach
    void setUp() {
        provider = new TokenAuthProvider(authProperties);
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
    void authenticate_token不匹配_抛AuthException() {
        when(authProperties.getToken()).thenReturn(SHARED_TOKEN);
        when(request.getHeader("Authorization")).thenReturn("Bearer wrong-token");
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_token为空_抛AuthException() {
        when(request.getHeader("Authorization")).thenReturn("Bearer   ");
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_共享token匹配_返回AuthContext() {
        when(authProperties.getToken()).thenReturn(SHARED_TOKEN);
        when(request.getHeader("Authorization")).thenReturn("Bearer " + SHARED_TOKEN);
        AuthContext ctx = provider.authenticate(request);
        assertThat(ctx).isNotNull();
    }
}
