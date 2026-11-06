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
 * 鉴权过滤器：拦截 {@code /api/v1/client/**}、{@code /api/v1/capability/**}、
 * {@code /api/v1/track**}、{@code /api/v1/plugin/**} 与 {@code /api/v1/admin/general-config}，
 * 校验共享 Token（{@code Authorization: Bearer <token>}）。
 *
 * <p>鉴权失败返回业务码 40101（HTTP 200 + JSON，与上报响应结构一致）；
 * 通过即放行，不携带任何鉴权上下文（token 为共享固定值，不绑定客户端身份）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthFilter extends OncePerRequestFilter {

    private static final String[] PROTECTED_PREFIXES = {
            "/api/v1/client/", "/api/v1/capability/", "/api/v1/track",
            "/api/v1/plugin/", "/api/v1/admin/general-config"};

    private final TokenAuthProvider tokenAuthProvider;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // 仅保护上报/查询/能力分析接口；其余路径（如 /api/v1/auth/**）不拦截
        String uri = request.getRequestURI();
        if (uri == null) {
            return true;
        }
        for (String prefix : PROTECTED_PREFIXES) {
            if (uri.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            tokenAuthProvider.authenticate(request);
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
