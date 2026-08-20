package com.dsh.manager.service.cache;

import com.dsh.manager.config.ClientRedisProperties;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Redis 会话缓存实现（{@code redis.enabled=true} 时启用）。
 *
 * <p>故障降级：Redis 不可达时写路径不阻塞（记 WARN 跳过），读路径返回 null 回退 DB。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class RedisSessionCacheService implements SessionCacheService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final StringRedisTemplate redisTemplate;
    private final ClientRedisProperties redisProperties;
    private final ObjectMapper objectMapper;

    @Override
    public void putSession(ClientSessionReport session) {
        String key = buildKey(session.getClientId(), session.getLoginTime());
        try {
            String json = objectMapper.writeValueAsString(session);
            Duration ttl = redisProperties.getSessionCacheTtl();
            redisTemplate.opsForValue().set(key, json, ttl);
        } catch (Exception e) {
            log.warn("[SessionCache] 写入失败(降级跳过) key={}, err={}", key, e.getMessage());
        }
    }

    @Override
    public ClientSessionReport getSession(String clientId, LocalDateTime loginTime) {
        String key = buildKey(clientId, loginTime);
        try {
            String json = redisTemplate.opsForValue().get(key);
            if (json == null) {
                return null;
            }
            return objectMapper.readValue(json, ClientSessionReport.class);
        } catch (Exception e) {
            log.warn("[SessionCache] 读取失败(回退DB) key={}, err={}", key, e.getMessage());
            return null;
        }
    }

    @Override
    public void evictSession(String clientId, LocalDateTime loginTime) {
        String key = buildKey(clientId, loginTime);
        try {
            redisTemplate.delete(key);
        } catch (Exception e) {
            log.warn("[SessionCache] 删除失败(降级跳过) key={}, err={}", key, e.getMessage());
        }
    }

    private String buildKey(String clientId, LocalDateTime loginTime) {
        return redisProperties.getKeyPrefix() + "session:" + clientId + ":" + loginTime.format(FMT);
    }
}
