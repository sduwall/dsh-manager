package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 全局限流配置（{@code dsh.rate-limit.*}）。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "dsh.rate-limit")
public class RateLimitProperties {

    /** Redis 广播频道：管理端改规则后通知各实例即时重载。 */
    private String redisChannel = "dsh:ratelimit:refresh";

    /** 限流计数键前缀。 */
    private String keyPrefix = "dsh:ratelimit:";
}
