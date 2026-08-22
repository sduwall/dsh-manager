package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.exception.AuthException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * 共享 Token 鉴权器（唯一鉴权方式）。
 *
 * <p>从请求头 {@code Authorization: Bearer <token>} 取值，与配置的固定共享 token
 * （{@code security.auth.token}）精确比对，通过即可——所有客户端共用一个 token 鉴权，
 * token 保持不变。客户端身份以上报请求体的 {@code clientId}（MAC）为准，token 不绑定具体客户端。
 *
 * <p>{@code apiKey} 仅作为客户端上报信息字段落库审计，不参与鉴权。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TokenAuthProvider {

    private static final String BEARER_PREFIX = "Bearer ";

    private final SecurityAuthProperties authProperties;

    /**
     * 校验请求携带的共享 token；失败抛 {@link AuthException}（统一 40101）。
     */
    public void authenticate(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            throw new AuthException("缺失请求头 Authorization: Bearer <token>");
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            throw new AuthException("token 不能为空");
        }
        if (!authProperties.getToken().equals(token)) {
            throw new AuthException("无效的 token");
        }
        // token 为共享固定凭据，不绑定 clientId；客户端身份由上报请求体的 clientId(MAC) 决定
    }
}
