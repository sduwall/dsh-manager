package com.dsh.manager.service.auth;

import com.dsh.manager.exception.AuthException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * Bearer 鉴权器：把 {@code Authorization: Bearer <access_token>} 交给标准 OIDC 验签器。
 *
 * <p>不再存在「共享静态 token / 写死账号密码」。任何调用方（管控端 SPA、桌面端、
 * 第三方脚本）都必须先向 OIDC IdP 用 Authorization Code + PKCE 换取 access_token。
 * 验签通过后返回真实用户身份，供审计字段与限流维度使用。
 */
@Component
@RequiredArgsConstructor
public class TokenAuthProvider {

    private static final String BEARER_PREFIX = "Bearer ";

    private final OidcTokenVerifier verifier;

    /** 校验请求携带的 access_token；失败抛 {@link AuthException}（统一 40101）。 */
    public OidcPrincipal authenticate(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            throw new AuthException("缺失请求头 Authorization: Bearer <access_token>");
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new AuthException("access_token 不能为空");
        }
        return verifier.verify(token);
    }
}
