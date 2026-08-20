package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.domain.enums.AuthMode;
import com.dsh.manager.exception.AuthException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 鉴权 Service：按 {@code security.auth.mode} 选择对应 {@link AuthProvider} 执行鉴权。
 *
 * <p>鉴权失败统一抛 {@link AuthException}（40101）。
 */
@Slf4j
@Service
public class AuthService {

    private final Map<AuthMode, AuthProvider> providerMap;
    private final SecurityAuthProperties authProperties;

    public AuthService(List<AuthProvider> providers, SecurityAuthProperties authProperties) {
        this.authProperties = authProperties;
        this.providerMap = new EnumMap<>(AuthMode.class);
        for (AuthProvider p : providers) {
            providerMap.put(p.supports(), p);
        }
        log.info("[Auth] 已注册鉴权提供者: {}", providerMap.keySet());
    }

    /**
     * 执行鉴权。
     */
    public AuthContext authenticate(HttpServletRequest request) {
        AuthMode mode = authProperties.getMode();
        AuthProvider provider = providerMap.get(mode);
        if (provider == null) {
            throw new AuthException("未配置鉴权提供者: " + mode);
        }
        return provider.authenticate(request);
    }
}
