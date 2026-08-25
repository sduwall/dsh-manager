package com.dsh.manager.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * traceId 过滤器：为每个请求自动注入链路 ID 到 MDC（key {@code TRACE_ID}），
 * 日志 pattern 中的 {@code %X{TRACE_ID}} 据此输出，业务代码无需任何改动。
 *
 * <p>放在 Filter 层且优先级最高，覆盖范围比 MVC 拦截器更广：
 * 鉴权失败（{@code AuthFilter}）、404、全局异常等未进入 Handler 的请求同样带 traceId。
 *
 * <p>traceId 来源优先级：
 * <ol>
 *   <li>复用上游透传的请求头（依次尝试 {@code X-Trace-Id}、{@code X-Request-Id}、{@code traceId}），
 *       实现客户端与服务端、以及多服务之间的链路串联；</li>
 *   <li>无有效上游值时生成 32 位无连字符 UUID。</li>
 * </ol>
 * 最终 traceId 会回写响应头 {@code X-Trace-Id}，便于客户端记录并反查服务端日志。
 *
 * <p>请求结束在 finally 中清理 MDC，避免 Tomcat 线程复用造成 traceId 串号。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    /** MDC key，与 logback-spring.xml 中 %X{TRACE_ID} 保持一致。 */
    public static final String TRACE_ID = "TRACE_ID";

    /** 链路 ID 回写的响应头。 */
    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    /** 上游 traceId 可用的请求头（按优先级尝试）。 */
    private static final String[] CANDIDATE_HEADERS = {"X-Trace-Id", "X-Request-Id", "traceId"};

    private static final int MAX_TRACE_ID_LENGTH = 64;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String traceId = resolveTraceId(request);
        MDC.put(TRACE_ID, traceId);
        response.setHeader(TRACE_ID_HEADER, traceId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(TRACE_ID);
        }
    }

    /** 优先复用上游 traceId，不存在或非法时生成新的。 */
    private String resolveTraceId(HttpServletRequest request) {
        for (String header : CANDIDATE_HEADERS) {
            String value = request.getHeader(header);
            if (isValid(value)) {
                return value.trim();
            }
        }
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 校验上游 traceId：非空、长度不超过 64，且仅含字母/数字/{@code -}/{@code _}。
     * 限制字符集可防止日志被换行等字符注入伪造。
     */
    private boolean isValid(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_TRACE_ID_LENGTH) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean allowed = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || c == '-' || c == '_';
            if (!allowed) {
                return false;
            }
        }
        return true;
    }
}
