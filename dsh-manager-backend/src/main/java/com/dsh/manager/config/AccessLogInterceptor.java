package com.dsh.manager.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 访问日志拦截器：统一打印请求进入/结束（含耗时、状态码），无需在各 Controller 方法里手写日志。
 *
 * <p>日志行自动携带 traceId（由 {@link TraceIdFilter} 写入 MDC），
 * 因此一次请求的 "-->"、业务日志、"&lt;--" 可通过同一 traceId 串联。
 *
 * <p>开关与慢请求阈值由 {@link AccessLogProperties}（{@code access.log.*}）配置。
 *
 * <p>仅记录请求行与 query 参数，不打印请求体，避免泄露密码等敏感信息、也避免重复读取请求流；
 * 请求体/响应体内容由 {@link AccessLogFilter} 在 Filter 层补充打印（含敏感字段掩码）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccessLogInterceptor implements HandlerInterceptor {

    /** 请求开始时间的 attribute key。 */
    private static final String START_TIME = AccessLogInterceptor.class.getName() + ".START_TIME";

    private final AccessLogProperties properties;

    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                             @NonNull Object handler) {
        if (!properties.isEnabled()) {
            return true;
        }
        request.setAttribute(START_TIME, System.currentTimeMillis());
        log.info("[Access] --> {} {}", request.getMethod(), fullPath(request));
        return true;
    }

    @Override
    public void afterCompletion(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                @NonNull Object handler, @Nullable Exception ex) {
        if (!properties.isEnabled()) {
            return;
        }
        long cost = cost(request);
        long slowThresholdMs = properties.getSlowThreshold().toMillis();
        if (ex != null) {
            log.warn("[Access] <-- {} {} status={} cost={}ms err={}", request.getMethod(), fullPath(request),
                    response.getStatus(), cost, ex.getMessage());
        } else if (cost >= slowThresholdMs) {
            log.warn("[Access] <-- {} {} status={} cost={}ms 慢请求(阈值={}ms)", request.getMethod(), fullPath(request),
                    response.getStatus(), cost, slowThresholdMs);
        } else {
            log.info("[Access] <-- {} {} status={} cost={}ms", request.getMethod(), fullPath(request),
                    response.getStatus(), cost);
        }
    }

    /** 请求路径（含 query 参数）。 */
    private String fullPath(HttpServletRequest request) {
        String query = request.getQueryString();
        return query == null || query.isEmpty() ? request.getRequestURI() : request.getRequestURI() + "?" + query;
    }

    /** 请求耗时；attribute 缺失时返回 -1。 */
    private long cost(HttpServletRequest request) {
        Object start = request.getAttribute(START_TIME);
        return start instanceof Long startMillis ? System.currentTimeMillis() - startMillis : -1L;
    }
}
