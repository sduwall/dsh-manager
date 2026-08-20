package com.dsh.manager.service.cache;

import com.dsh.manager.config.ClientRedisProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Redis 鉴权缓存实现（{@code redis.enabled=true} 时启用）。
 *
 * <p>正缓存：{@code auth:apikey:{apiKey}} → clientId，TTL=auth-cache-ttl。
 * 负缓存：存 {@code __INVALID__} 标记，短 TTL 防穿透。
 * 故障降级：Redis 不可达时记 WARN，返回 null 回退实时查询。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class RedisAuthCacheService implements AuthCacheService {

    private static final String NEGATIVE_MARKER = "__INVALID__";
    private static final Duration NEGATIVE_TTL = Duration.ofSeconds(30);

    private final StringRedisTemplate redisTemplate;
    private final ClientRedisProperties redisProperties;

    @Override
    public AuthCacheEntry get(String apiKey) {
        String key = buildKey(apiKey);
        try {
            String val = redisTemplate.opsForValue().get(key);
            if (val == null) {
                return null;
            }
            return NEGATIVE_MARKER.equals(val) ? AuthCacheEntry.invalid() : AuthCacheEntry.valid(val);
        } catch (Exception e) {
            log.warn("[AuthCache] 读取失败(回退查询) key={}, err={}", key, e.getMessage());
            return null;
        }
    }

    @Override
    public void put(String apiKey, String clientId) {
        String key = buildKey(apiKey);
        try {
            redisTemplate.opsForValue().set(key, clientId, redisProperties.getAuthCacheTtl());
        } catch (Exception e) {
            log.warn("[AuthCache] 写入失败(降级跳过) key={}, err={}", key, e.getMessage());
        }
    }

    @Override
    public void putNegative(String apiKey) {
        String key = buildKey(apiKey);
        try {
            redisTemplate.opsForValue().set(key, NEGATIVE_MARKER, NEGATIVE_TTL);
        } catch (Exception e) {
            log.warn("[AuthCache] 负缓存写入失败(降级跳过) key={}, err={}", key, e.getMessage());
        }
    }

    private String buildKey(String apiKey) {
        return redisProperties.getKeyPrefix() + "auth:apikey:" + apiKey;
    }
}
