package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 访问日志配置（{@code access.log.*}）。
 *
 * <p>Duration 字段支持 {@code ms/s/m/h} 后缀绑定，如 {@code 2s}、{@code 500ms}。
 * 配合配置中心可热更新，无需重启即可调整慢请求判定标准。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "access.log")
public class AccessLogProperties {

    /** 访问日志开关；关闭后不输出请求进入/结束日志。 */
    private boolean enabled = true;

    /** 慢请求阈值；请求耗时达到该值以 WARN 输出，便于排查性能问题。 */
    private Duration slowThreshold = Duration.ofSeconds(2);

    /** 请求/响应体日志打印最大字节数；超出截断并在末尾标注原始大小。 */
    private int maxBodyBytes = 2048;
}
