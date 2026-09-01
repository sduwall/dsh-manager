package com.dsh.manager.service.cache;

import com.dsh.manager.config.ClientRedisProperties;
import com.dsh.manager.config.ReleaseProperties;
import com.dsh.manager.domain.vo.ReleaseNoteVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 最新版本缓存 Redis 实现（{@code redis.enabled=true}）。
 *
 * <p>value 为最新版本 VO 的 JSON；任何异常均降级为"缓存未命中"，由调用方回查 DB。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class RedisReleaseLatestCache implements ReleaseLatestCache {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final ClientRedisProperties redisProperties;
    private final ReleaseProperties releaseProperties;

    @Override
    public ReleaseNoteVO get() {
        try {
            String json = redisTemplate.opsForValue().get(key());
            if (json == null || json.isEmpty()) {
                return null;
            }
            return objectMapper.readValue(json, ReleaseNoteVO.class);
        } catch (Exception e) {
            log.warn("[ReleaseCache] 读取缓存失败(降级查DB), err={}", e.getMessage());
            return null;
        }
    }

    @Override
    public void put(ReleaseNoteVO latest) {
        if (latest == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(key(), objectMapper.writeValueAsString(latest),
                    releaseProperties.getCacheTtl().toMillis(), TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            log.warn("[ReleaseCache] 写入缓存失败(忽略), err={}", e.getMessage());
        }
    }

    @Override
    public void evict() {
        try {
            redisTemplate.delete(key());
        } catch (Exception e) {
            log.warn("[ReleaseCache] 失效缓存失败(等待TTL兜底), err={}", e.getMessage());
        }
    }

    private String key() {
        return redisProperties.getKeyPrefix() + "release:latest";
    }
}
