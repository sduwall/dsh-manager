package com.dsh.manager.service.auth;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.exception.AuthException;
import com.dsh.manager.exception.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 鉴权过滤器：拦截 {@code /api/v1/client/**}，校验 API Key/Token。
 *
 * <p>鉴权失败返回业务码 40101（HTTP 200 + JSON，与上报响应结构一致）；
 * 成功将 {@link AuthContext} 存入请求属性 {@link #ATTR_AUTH_CONTEXT}。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthFilter extends OncePerRequestFilter {

    public static final String ATTR_AUTH_CONTEXT = "authContext";
    private static final String PROTECTED_PREFIX = "/api/v1/client/";

    private final AuthService authService;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // 仅保护 /api/v1/client/**（上报与查询接口）
        String uri = request.getRequestURI();
        return uri == null || !uri.startsWith(PROTECTED_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            AuthContext context = authService.authenticate(request);
            request.setAttribute(ATTR_AUTH_CONTEXT, context);
            chain.doFilter(request, response);
        } catch (AuthException e) {
            log.warn("[AuthFilter] 鉴权失败: {}", e.getMessage());
            writeAuthFailed(response, e.getMessage());
        }
    }

    private void writeAuthFailed(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ApiResult<Void> result = ApiResult.fail(ErrorCode.AUTH_FAILED, message);
        objectMapper.writeValue(response.getWriter(), result);
    }
}
