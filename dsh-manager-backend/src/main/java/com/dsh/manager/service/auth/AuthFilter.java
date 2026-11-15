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
 * 鉴权过滤器：<b>默认所有接口都必须携带有效 OIDC access_token</b>，
 * 只有在通用配置表的 {@code authPermitAllPaths} 清单中登记的路径才匿名放行。
 *
 * <p>此前是「列出哪些前缀要保护」的白名单式判定，新增接口一旦忘记登记就会失去鉴权；
 * 现在反过来，新增接口自动受保护，只有确实需要匿名访问时才需在管控端「通用配置」里登记。
 *
 * <p>清单来源见 {@link AuthPermitPaths}：读的是 {@code GeneralSettingService} 的进程内不可变快照，
 * 管理端保存配置后由版本探测 / Redis 广播刷新，<b>改配置即时生效、无需重启服务</b>；
 * 配置表缺行时才回退到启动配置 {@code security.auth.permit-all-paths}（默认零豁免）。
 *
 * <p>验签通过后把真实用户写入 {@link AuthContext}，供上传、下载记录、操作人字段与限流读取；
 * 请求结束（含异常）一定清理，避免线程复用串号。
 *
 * <p>鉴权失败沿用项目既有的「HTTP 200 + 业务码 40101 + JSON」契约（老客户端与前端拦截器兼容），
 * 同时按 RFC 6750 补上标准 {@code WWW-Authenticate: Bearer error="invalid_token"} 响应头。
 *
 * <p>协议级例外：CORS 预检 OPTIONS 按规范不携带 {@code Authorization}，必须放行；
 * 预检之后的真实业务请求仍全部验证。ERROR dispatch 由 OncePerRequestFilter 默认跳过
 * （异常转发不需要、也不应该再做一次鉴权）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthFilter extends OncePerRequestFilter {

    private final TokenAuthProvider tokenAuthProvider;
    private final ObjectMapper objectMapper;
    private final AuthPermitPaths authPermitPaths;

    /** 返回 true = 跳过鉴权；false = 必须校验 Bearer token。 */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        return authPermitPaths.isPermitted(request.getRequestURI());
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
