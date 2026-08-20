package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Redis 加速层配置（{@code redis.*}）。
 *
 * <p>对应需求第 9 节。{@code redis.enabled=false} 时业务侧不调用任何 Redis 操作；
 * {@code spring.data.redis.*} 仅负责连接，二者独立。
 * DB 始终为唯一真实数据源，Redis 仅加速，故障降级到 DB。
 *
 * <p>命名避开与 {@code org.springframework.boot.autoconfigure.data.redis.RedisProperties} 冲突。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "redis")
public class ClientRedisProperties {

    /** 【总开关】false=旁路所有 Redis 逻辑，纯走 DB；true=启用加速场景。 */
    private boolean enabled = true;

    /** 在线会话缓存 TTL（兜底过期，主要靠 CLOSE/TIMEOUT 主动删）。 */
    private Duration sessionCacheTtl = Duration.ofMinutes(30);

    /** 鉴权凭据缓存 TTL。 */
    private Duration authCacheTtl = Duration.ofMinutes(10);

    /** Redis key 统一前缀，避免与其他业务冲突。 */
    private String keyPrefix = "client:";
}
