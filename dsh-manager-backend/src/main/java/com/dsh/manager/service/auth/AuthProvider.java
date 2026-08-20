package com.dsh.manager.service.auth;

import com.dsh.manager.domain.enums.AuthMode;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 鉴权提供者。每种 {@link AuthMode} 一个实现（API_KEY 一期 / TOKEN 二期）。
 *
 * <p>鉴权失败抛 {@link com.dsh.manager.exception.AuthException}（统一 40101）。
 */
public interface AuthProvider {

    /** 该提供者支持的鉴权方式。 */
    AuthMode supports();

    /**
     * 从请求中提取凭证并校验，返回鉴权上下文。
     *
     * @param request HTTP 请求
     * @return 鉴权上下文（含 clientId/身份）
     */
    AuthContext authenticate(HttpServletRequest request);
}
