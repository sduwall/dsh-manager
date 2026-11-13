package com.dsh.manager.service.auth;

import com.dsh.manager.exception.AuthException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Bearer 鉴权器单测：静态共享 token 已删除，改为委托标准 OIDC 验签器。
 */
@ExtendWith(MockitoExtension.class)
class TokenAuthProviderTest {

    @Mock
    private OidcTokenVerifier verifier;
    @Mock
    private HttpServletRequest request;

    private TokenAuthProvider provider;

    @BeforeEach
    void setUp() {
        provider = new TokenAuthProvider(verifier);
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
    void authenticate_token为空_抛AuthException() {
        when(request.getHeader("Authorization")).thenReturn("Bearer   ");
        assertThatThrownBy(() -> provider.authenticate(request)).isInstanceOf(AuthException.class);
    }

    @Test
    void authenticate_验签失败_抛AuthException() {
        when(request.getHeader("Authorization")).thenReturn("Bearer forged.jwt.token");
        when(verifier.verify("forged.jwt.token")).thenThrow(new AuthException("签名校验失败"));
        assertThatThrownBy(() -> provider.authenticate(request))
                .isInstanceOf(AuthException.class)
                .hasMessageContaining("签名校验失败");
    }

    @Test
    void authenticate_合法OIDC令牌_返回真实用户() {
        OidcPrincipal principal = new OidcPrincipal("u-001", "alice", "张三",
                "alice@example.com", "dsh-manager-console", "openid profile email", 0L);
        when(request.getHeader("Authorization")).thenReturn("Bearer valid.jwt.token");
        when(verifier.verify(anyString())).thenReturn(principal);
        assertThat(provider.authenticate(request).stableId()).isEqualTo("u-001");
        assertThat(provider.authenticate(request).operatorName()).isEqualTo("张三");
    }
}
