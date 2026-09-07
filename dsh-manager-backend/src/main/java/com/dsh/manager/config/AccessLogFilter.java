package com.dsh.manager.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * 访问日志过滤器（增量）：仅补充打印请求体与响应体内容，
 * 与 {@link AccessLogInterceptor}（请求行/耗时/状态码）职责分离，向前兼容。
 *
 * <p>实现要点：
 * <ol>
 *   <li>用 {@link ContentCachingRequestWrapper}/{@link ContentCachingResponseWrapper} 缓存
 *       请求体与响应体，{@code doFilter} 结束后统一读取打印；</li>
 *   <li>响应体读取后必须 {@code copyBodyToResponse()} 回写，否则客户端收不到响应；</li>
 *   <li>请求体仅当被下游读取（如 {@code @RequestBody}）后才有缓存内容，
 *       GET 等无 body / form 表单场景不打印请求体，属预期；</li>
 *   <li>敏感字段（password/token/secret 等）打印时掩码为 {@code ***}；
 *       body 超过 {@code access.log.max-body-bytes} 截断并标注原始大小；</li>
 *   <li>非文本响应（图片/文件下载等）不打印内容，仅输出大小。</li>
 * </ol>
 *
 * <p>日志行自动携带 traceId（由 {@link TraceIdFilter} 写入 MDC），与业务日志可串联。
 * 开关与截断长度见 {@link AccessLogProperties}（{@code access.log.*}）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class AccessLogFilter extends OncePerRequestFilter {

    /** 敏感 JSON 字段名（大小写不敏感），匹配到的值统一打印为 ***。 */
    private static final Pattern SENSITIVE_KEY = Pattern.compile(
            "(\"(?:password|oldPassword|newPassword|token|secret|apiSecret|authorization)\"\\s*:\\s*\")[^\"]*(\")",
            Pattern.CASE_INSENSITIVE);

    private final AccessLogProperties properties;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!properties.isEnabled()) {
            chain.doFilter(request, response);
            return;
        }

        ContentCachingRequestWrapper reqWrap = new ContentCachingRequestWrapper(request);
        ContentCachingResponseWrapper respWrap = new ContentCachingResponseWrapper(response);
        try {
            chain.doFilter(reqWrap, respWrap);
        } finally {
            try {
                logBodies(reqWrap, respWrap);
            } finally {
                // 必须把缓存内容回写真实响应，否则客户端收不到响应体
                respWrap.copyBodyToResponse();
            }
        }
    }

    /** 打印请求体/响应体（无内容不打印）。 */
    private void logBodies(ContentCachingRequestWrapper reqWrap, ContentCachingResponseWrapper respWrap) {
        String method = reqWrap.getMethod();
        String path = fullPath(reqWrap);

        String reqBody = bodyOf(reqWrap.getContentAsByteArray());
        if (!reqBody.isEmpty()) {
            log.info("[Access] 请求体 {} {}: {}", method, path, mask(reqBody));
        }

        String respBody = responseBody(respWrap);
        if (!respBody.isEmpty()) {
            log.info("[Access] 响应体 {} {} status={}: {}", method, path, respWrap.getStatus(), mask(respBody));
        }
    }

    /** 请求路径（含 query 参数）。 */
    private String fullPath(HttpServletRequest request) {
        String query = request.getQueryString();
        return query == null || query.isEmpty() ? request.getRequestURI() : request.getRequestURI() + "?" + query;
    }

    /** 响应体：非文本类型仅输出大小，避免二进制/大文件刷日志。 */
    private String responseBody(ContentCachingResponseWrapper respWrap) {
        byte[] content = respWrap.getContentAsByteArray();
        if (content == null || content.length == 0) {
            return "";
        }
        String contentType = respWrap.getContentType();
        boolean textLike = contentType == null
                || contentType.contains("json") || contentType.contains("text")
                || contentType.contains("xml") || contentType.contains("html")
                || contentType.contains("form") || contentType.contains("plain");
        if (!textLike) {
            return "[binary " + content.length + "B]";
        }
        return bodyOf(content);
    }

    /** 字节内容转字符串，超出 maxBodyBytes 截断并标注原始大小。 */
    private String bodyOf(byte[] content) {
        if (content == null || content.length == 0) {
            return "";
        }
        int max = properties.getMaxBodyBytes();
        boolean truncated = content.length > max;
        String text = new String(content, 0, Math.min(content.length, max), StandardCharsets.UTF_8);
        return truncated ? text + "...(truncated " + content.length + "B)" : text;
    }

    /** 敏感字段值掩码为 ***。 */
    private String mask(String text) {
        return SENSITIVE_KEY.matcher(text).replaceAll("$1***$2");
    }
}
