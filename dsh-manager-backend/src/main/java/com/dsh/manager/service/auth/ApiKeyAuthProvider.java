package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.domain.enums.AuthMode;
import com.dsh.manager.exception.AuthException;
import com.dsh.manager.service.cache.AuthCacheService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * API_KEY 鉴权提供者（一期）。
 *
 * <p>从请求头 {@code X-Api-Key} 取值，校验有效性并反查 clientId（内存映射占位）。
 * Redis 启用时缓存鉴权结果（正缓存 TTL=auth-cache-ttl，负缓存短 TTL 防穿透）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApiKeyAuthProvider implements AuthProvider {

    /** API Key 请求头名。 */
    public static final String HEADER_API_KEY = "X-Api-Key";

    private final SecurityAuthProperties authProperties;
    private final AuthCacheService authCacheService;

    @Override
    public AuthMode supports() {
        return AuthMode.API_KEY;
    }

    @Override
    public AuthContext authenticate(HttpServletRequest request) {
        String apiKey = request.getHeader(HEADER_API_KEY);
        if (apiKey == null || apiKey.isBlank()) {
            throw new AuthException("缺失 API Key 请求头: " + HEADER_API_KEY);
        }

        // Redis 鉴权缓存加速：命中正缓存直接返回，命中负缓存直接拒绝
        AuthCacheService.AuthCacheEntry cached = authCacheService.get(apiKey);
        if (cached != null) {
            if (cached.valid()) {
                return new AuthContext(cached.clientId(), null);
            }
            throw new AuthException("无效的 API Key（负缓存命中）");
        }

        // 缓存未命中，回查
        if (authProperties.getApiKeys() == null || authProperties.getApiKeys().isEmpty()) {
            log.warn("[Auth] 未配置 security.auth.api-keys 映射，所有 API Key 校验将失败");
            authCacheService.putNegative(apiKey);
            throw new AuthException("API Key 校验失败");
        }
        String clientId = authProperties.getApiKeys().get(apiKey);
        if (clientId == null || clientId.isBlank()) {
            authCacheService.putNegative(apiKey);
            throw new AuthException("无效的 API Key");
        }

        // 正向缓存
        authCacheService.put(apiKey, clientId);
        return new AuthContext(clientId, null);
    }
}
