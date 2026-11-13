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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 鉴权过滤器：拦截 {@code /api/v1/client/**}、{@code /api/v1/capability/**}、
 * {@code /api/v1/track**}、{@code /api/v1/plugin/**} 与 {@code /api/v1/admin/general-config}，
 * 校验 OIDC access_token（{@code Authorization: Bearer <token>}）。
 *
 * <p>验签通过后把真实用户写入 {@link AuthContext}，供上传、下载记录、操作人字段与限流读取；
 * 请求结束（含异常）一定清理，避免线程复用串号。
 *
 * <p>鉴权失败沿用项目既有的「HTTP 200 + 业务码 40101 + JSON」契约（老客户端与前端拦截器兼容），
 * 同时按 RFC 6750 补上标准 {@code WWW-Authenticate: Bearer error="invalid_token"} 响应头。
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
            OidcPrincipal principal = tokenAuthProvider.authenticate(request);
            AuthContext.set(request, principal);
            try {
                chain.doFilter(request, response);
            } finally {
                AuthContext.clear(request);
            }
        } catch (AuthException e) {
            log.warn("[AuthFilter] OIDC 鉴权失败: {}", e.getMessage());
            writeAuthFailed(response, e.getMessage());
        }
    }

    private void writeAuthFailed(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        // 纯 ASCII，避免 Tomcat 丢弃非 ASCII 头值；中文原因只放 JSON body。
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE,
                "Bearer realm=\"dsh-manager\", error=\"invalid_token\"");
        ApiResult<Void> result = ApiResult.fail(ErrorCode.AUTH_FAILED, message);
        objectMapper.writeValue(response.getWriter(), result);
    }
}
