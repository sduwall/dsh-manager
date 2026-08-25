package com.dsh.manager.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置：注册日志链路追踪相关拦截器。
 *
 * <p>traceId 本身由 {@link TraceIdFilter}（Filter 层，最高优先级）注入 MDC，
 * 覆盖范围比拦截器更广（含鉴权失败、404、静态资源等未进入 Handler 的请求）；
 * 本类注册的 {@link AccessLogInterceptor} 负责在 Handler 层统一输出访问日志（耗时/状态码），
 * 使所有接口无需改动方法代码即可自动获得链路日志。
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AccessLogInterceptor accessLogInterceptor;

    @Override
    public void addInterceptors(@NonNull InterceptorRegistry registry) {
        registry.addInterceptor(accessLogInterceptor)
                .addPathPatterns("/**")
                .order(0);
    }
}
