package com.dsh.manager.config;

import com.dsh.manager.service.audit.AuditInterceptor;
import com.dsh.manager.service.ratelimit.ApiRateLimitInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置：注册日志链路追踪与全局 API 限流拦截器。
 *
 * <p>traceId 本身由 {@link TraceIdFilter}（Filter 层，最高优先级）注入 MDC，
 * 覆盖范围比拦截器更广（含鉴权失败、404、静态资源等未进入 Handler 的请求）；
 * 本类注册的 {@link AccessLogInterceptor} 负责在 Handler 层统一输出访问日志（耗时/状态码），
 * {@link AccessLogFilter} 在 Filter 层补充打印请求体/响应体内容（含敏感字段掩码），
 * 两者职责分离、向前兼容，接口无需改动即可获得完整链路日志。
 *
 * <p>{@link ApiRateLimitInterceptor} 注册于 {@code /api/**}，在鉴权过滤器之后执行，
 * 默认无规则即不限流；命中规则时按维度原子计数，超额返回 429。
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AccessLogInterceptor accessLogInterceptor;
    private final ApiRateLimitInterceptor apiRateLimitInterceptor;
    private final AuditInterceptor auditInterceptor;

    @Override
    public void addInterceptors(@NonNull InterceptorRegistry registry) {
        registry.addInterceptor(accessLogInterceptor)
                .addPathPatterns("/**")
                .order(0);
        registry.addInterceptor(apiRateLimitInterceptor)
                .addPathPatterns("/api/**")
                .order(5);
        // 只读接口识别（@ReadOnlyApi）：必须在 Handler 层、审计过滤器之外打标记
        registry.addInterceptor(auditInterceptor)
                .addPathPatterns("/api/**")
                .order(10);
    }
}
