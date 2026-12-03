package com.dsh.manager.service.audit;

import com.dsh.manager.domain.entity.AuditLog;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 变更操作审计：所有非 GET 的 {@code /api/**} 请求都会被记录一条待审日志。
 *
 * <p>为什么用过滤器而不是在每个 Service 里手写：审计要「默认覆盖」。注解式方案一旦
 * 新接口忘了标注就静默失去审计；这里按 HTTP 语义统一拦截，新增接口自动被记录。
 *
 * <p>只审管理端变更：客户端高频上报（会话心跳、能力快照、埋点、反馈提交）走
 * {@code audit.ignore-paths} 白名单排除，避免把审计表刷成流水。
 *
 * <p>响应体里的业务码也参与判定：本项目失败也回 HTTP 200（{@code code != 0}），
 * 只看 status 会把「被拒绝的非法修改」记成成功，所以读响应 JSON 的 code/message。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class AuditFilter extends OncePerRequestFilter {

    private static final AntPathMatcher MATCHER = new AntPathMatcher();
    private static final int MAX_BODY = 2000;

    private final AuditService auditService;

    /** 客户端高频上报免审（逗号分隔，Ant 风格）。 */
    @Value("${audit.ignore-paths:/api/v1/client/session/**,/api/v1/capability/upload/**,"
            + "/api/v1/track/**,/api/v1/compat/fix-request/report,/api/v1/feedback/submit,"
            + "/api/v1/feedback/*/attachment*}")
    private String ignorePaths;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)
                || "OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        String uri = request.getRequestURI();
        if (uri == null || !uri.startsWith("/api/")) {
            return true;
        }
        for (String pattern : ignorePaths.split(",")) {
            if (!pattern.isBlank() && MATCHER.match(pattern.trim(), uri)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        long start = System.currentTimeMillis();
        String contentType = request.getContentType();
        boolean json = contentType != null && contentType.toLowerCase(Locale.ROOT).contains("json");
        // 文件上传不缓存请求体：把几十 MB 的二进制读进内存既无意义又危险。
        HttpServletRequest requestToUse = json ? new ContentCachingRequestWrapper(request) : request;
        ContentCachingResponseWrapper responseToUse = new ContentCachingResponseWrapper(response);
        Throwable failure = null;
        try {
            chain.doFilter(requestToUse, responseToUse);
        } catch (Throwable t) {
            failure = t;
            throw t;
        } finally {
            try {
                record(request, requestToUse, responseToUse, start, failure);
            } catch (Exception e) {
                log.warn("[Audit] 记录失败（忽略）", e);
            } finally {
                responseToUse.copyBodyToResponse();
            }
        }
    }

    private void record(HttpServletRequest original, HttpServletRequest request,
                        ContentCachingResponseWrapper response, long start, Throwable failure) {
        String uri = original.getRequestURI();
        // POST 也可能是查询：Handler 层识别到 @ReadOnlyApi 会打标记，这里直接放弃落库。
        if (Boolean.TRUE.equals(original.getAttribute(AuditInterceptor.SKIP_ATTRIBUTE))) {
            return;
        }
        String module = AuditClassifier.module(uri);
        String action = AuditClassifier.action(original.getMethod(), uri);

        String body = "";
        if (request instanceof ContentCachingRequestWrapper wrapper) {
            byte[] buf = wrapper.getContentAsByteArray();
            if (buf.length > 0) {
                body = mask(new String(buf, StandardCharsets.UTF_8));
            }
        }

        // 业务失败也回 HTTP 200，必须读响应信封的 code，否则「被拒的非法修改」会被记成成功。
        String result = "SUCCESS";
        Integer httpStatus = response.getStatus();
        String error = null;
        if (failure != null) {
            result = "FAIL";
            error = failure.getMessage();
        } else {
            String resp = new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
            if (resp.contains("\"code\"")) {
                int idx = resp.indexOf("\"code\"");
                String tail = resp.substring(idx + 6).replaceAll("[^0-9-]", "");
                if (!tail.isEmpty() && !tail.startsWith("0")) {
                    result = "FAIL";
                    error = extractMessage(resp);
                } else if (resp.contains("\"code\":0")) {
                    result = "SUCCESS";
                }
            }
            if (httpStatus != null && httpStatus >= 400) {
                result = "FAIL";
                if (error == null) {
                    error = "HTTP " + httpStatus;
                }
            }
        }

        AuditLog row = new AuditLog();
        row.setModule(module);
        row.setModuleLabel(AuditClassifier.moduleLabel(module));
        row.setAction(action);
        row.setActionLabel(AuditClassifier.actionLabel(action));
        row.setTargetType(module.toUpperCase(Locale.ROOT));
        row.setTargetHint(uri.length() > 200 ? uri.substring(0, 200) : uri);
        row.setTargetId(lastSegment(uri));
        row.setRequestMethod(original.getMethod());
        row.setRequestUri(uri.length() > 300 ? uri.substring(0, 300) : uri);
        row.setQueryString(original.getQueryString() == null ? "" : truncate(original.getQueryString(), 500));
        row.setRequestBody(body);
        row.setClientIp(clientIp(original));
        row.setUserAgent(original.getHeader("User-Agent") == null ? "" : truncate(original.getHeader("User-Agent"), 256));
        row.setResult(result);
        row.setHttpStatus(httpStatus);
        row.setErrorMessage(error == null ? null : truncate(error, 500));
        row.setDurationMs(System.currentTimeMillis() - start);

        OidcPrincipal principal = AuthContext.auditPrincipal();
        if (principal != null) {
            row.setActorType("ADMIN");
            row.setOperatorSub(principal.stableId());
            row.setOperatorName(principal.operatorName());
        } else if (body.contains("clientId") || body.contains("clientMac")) {
            // 免登录的客户端写接口：至少留下设备标识，便于追到哪台机器。
            row.setActorType("CLIENT");
            row.setOperatorName(extractJsonValue(body, "clientId"));
        } else {
            row.setActorType("ANONYMOUS");
            row.setOperatorName("");
        }
        auditService.record(row);
    }

    private static String lastSegment(String uri) {
        String path = uri == null ? "" : uri.split("\\?")[0];
        String[] parts = path.split("/");
        return parts.length == 0 ? "" : parts[parts.length - 1];
    }

    private static String clientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) {
            return truncate(ip.split(",")[0].trim(), 64);
        }
        ip = request.getHeader("X-Real-IP");
        return ip == null || ip.isBlank() ? request.getRemoteAddr() : truncate(ip, 64);
    }

    /** 脱敏：密码/令牌/密钥一类字段一律替换成 ***，即使有人误传也不落盘。 */
    static String mask(String body) {
        String masked = body.replaceAll(
                "(?i)(\"(?:password|passwd|token|secret|apiKey|api_key|authorization|accessToken|refreshToken)\"\\s*:\\s*)\"[^\"]*\"",
                "$1\"***\"");
        return truncate(masked, MAX_BODY);
    }

    private static String extractMessage(String resp) {
        int idx = resp.indexOf("\"message\"");
        if (idx < 0) {
            return null;
        }
        int start = resp.indexOf('"', idx + 9);
        int end = start < 0 ? -1 : resp.indexOf('"', start + 1);
        return start < 0 || end < 0 ? null : resp.substring(start + 1, end);
    }

    private static String extractJsonValue(String body, String key) {
        int idx = body.indexOf("\"" + key + "\"");
        if (idx < 0) {
            return "";
        }
        int start = body.indexOf('"', idx + key.length() + 2);
        int end = start < 0 ? -1 : body.indexOf('"', start + 1);
        return start < 0 || end < 0 ? "" : truncate(body.substring(start + 1, end), 128);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
