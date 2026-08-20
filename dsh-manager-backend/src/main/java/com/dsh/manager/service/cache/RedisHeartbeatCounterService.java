package com.dsh.manager.service.cache;

import com.dsh.manager.config.ClientRedisProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Redis 心跳序号计数实现（{@code redis.enabled=true}）。
 *
 * <p>{@code INCR} 原子递增，首次设置 TTL（24h）防 key 堆积；故障降级返回 -1。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class RedisHeartbeatCounterService implements HeartbeatCounterService {

    private static final Duration KEY_TTL = Duration.ofHours(24);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final StringRedisTemplate redisTemplate;
    private final ClientRedisProperties redisProperties;

    @Override
    public long increment(String clientId, LocalDateTime loginTime) {
        String key = redisProperties.getKeyPrefix() + "hb:" + clientId + ":" + loginTime.format(FMT);
        try {
            Long seq = redisTemplate.opsForValue().increment(key);
            if (seq != null && seq == 1L) {
                redisTemplate.expire(key, KEY_TTL);
            }
            return seq == null ? -1L : seq;
        } catch (Exception e) {
            log.warn("[HeartbeatCounter] INCR 失败(回退哈希采样) {}#{}, err={}", clientId, loginTime, e.getMessage());
            return -1L;
        }
    }
}
