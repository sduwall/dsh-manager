package com.dsh.manager.service.ratelimit;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.IpUtils;
import com.dsh.manager.config.RateLimitProperties;
import com.dsh.manager.domain.entity.ApiRateLimitRule;
import com.dsh.manager.domain.enums.RateLimitScope;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 全局 API 限流拦截器：注册到 {@code /api/**}。
 *
 * <p>行为：
 * <ul>
 *   <li>无命中规则 → 直接放行（默认不限流，符合「不配置即不限流」）；</li>
 *   <li>命中 enabled 规则 → 按维度（IP/TOKEN/CLIENT/GLOBAL/API）解析计数键，
 *       并额外拼接「命中的 API 路径」，使同一维度下不同 API 独立计数；
 *       调用 {@link RateCounter} 原子计数；超额返回 429（HTTP 429 + 业务码 42901）；</li>
 *   <li>维度值无法解析时降级为 IP，保证始终有计数键，不会误放行。</li>
 * </ul>
 *
 * <p>放在鉴权过滤器（{@code AuthFilter}，仅保护 client 路径）之后，因此请求头中
 * 的 {@code Authorization} 在客户端侧必然可用；admin 路径无 token 时按 IP 维度计数。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApiRateLimitInterceptor implements HandlerInterceptor {

    private static final AntPathMatcher MATCHER = new AntPathMatcher();
    private static final String BEARER_PREFIX = "Bearer ";

    private final RateLimitRuleCache ruleCache;
    private final RateCounter rateCounter;
    private final RateLimitProperties rateLimitProperties;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        ApiRateLimitRule matched = ruleCache.match(request.getRequestURI());
        if (matched == null) {
            return true;
        }
        String scopeValue = resolveScope(RateLimitScope.of(matched.getScope()), request);
        // 计数键始终包含命中的 API 路径，使同一维度下不同 API 独立限额
        // （例如对某一 CLIENT，反馈提交与版本列表可设置不同阈值）
        String apiPath = matched.getPathPattern() != null ? matched.getPathPattern() : request.getRequestURI();
        String key = rateLimitProperties.getKeyPrefix() + matched.getId() + ":" + scopeValue + ":" + apiPath;
        boolean allowed = rateCounter.tryAcquire(key, matched.getWindowSeconds(), matched.getLimitCount());
        if (!allowed) {
            log.warn("[RateLimit] 触发限流 rule={}({}), scope={}, uri={}",
                    matched.getId(), matched.getPathPattern(), matched.getScope(), request.getRequestURI());
            writeTooManyRequests(response);
            return false;
        }
        return true;
    }

    /** 解析限流维度值；任何维度解析失败均降级为客户端 IP，保证有键可计数。 */
    private String resolveScope(RateLimitScope scope, HttpServletRequest request) {
        switch (scope) {
            case GLOBAL:
            case API:
                return scope.name().toLowerCase();
            case TOKEN: {
                // OIDC 场景下按真实用户 sub 计数（同一用户换设备/换令牌仍一致）；
                // 无鉴权上下文时退化为令牌摘要，绝不把 JWT 明文写进 Redis 计数键。
                OidcPrincipal principal = AuthContext.current();
                if (principal != null && !principal.stableId().isBlank()) {
                    return "sub:" + principal.stableId();
                }
                String token = bearerToken(request);
                return token != null ? "tok:" + digest(token) : fallbackIp(request);
            }
            case CLIENT: {
                String clientId = request.getHeader("X-Client-Id");
                if (clientId != null && !clientId.isBlank()) {
                    return clientId.trim();
                }
                return fallbackIp(request);
            }
            case IP:
            default:
                return fallbackIp(request);
        }
    }

    private String fallbackIp(HttpServletRequest request) {
        String ip = IpUtils.resolveClientIp(request);
        return ip != null ? ip : request.getRemoteAddr();
    }

    private String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String token = header.substring(BEARER_PREFIX.length()).trim();
            return token.isEmpty() ? null : token;
        }
        return null;
    }

    private static String digest(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(32);
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", hash[i]));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return "sha-unavailable";
        }
    }

    private void writeTooManyRequests(HttpServletResponse response) throws IOException {
        response.setStatus(429);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(),
                ApiResult.fail(ErrorCode.TOO_MANY_REQUESTS, "请求过于频繁，请稍后再试"));
    }
}
