package com.dsh.manager.service.config;

import com.dsh.manager.config.GeneralSettingProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis 加速层实现（redis.enabled=true 时装配）。
 *
 * <p> Pub/Sub 只发版本号；带版本的全量只读快照用于节点冷启动，
 * 校验版本一致才采用，避免 Redis 副本比 DB 旧时被误用。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "true")
public class RedisGeneralSettingSupport implements GeneralSettingRedisSupport {

    private final StringRedisTemplate redisTemplate;
    private final GeneralSettingProperties properties;

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public void publishVersion(long version) {
        try {
            redisTemplate.convertAndSend(properties.getRedisChannel(), String.valueOf(version));
        } catch (Exception e) {
            log.warn("[GeneralSetting] 版本广播失败(等待定时探测兜底), err={}", e.getMessage());
        }
    }

    @Override
    public String readSnapshot(long expectedVersion) {
        try {
            String redisVersion = redisTemplate.opsForValue().get(properties.getRedisVersionKey());
            if (redisVersion == null || !redisVersion.equals(String.valueOf(expectedVersion))) {
                return null;
            }
            return redisTemplate.opsForValue()
                    .get(properties.getRedisSnapshotKeyPrefix() + expectedVersion);
        } catch (Exception e) {
            log.warn("[GeneralSetting] 读 Redis 只读快照失败(回源 DB), err={}", e.getMessage());
            return null;
        }
    }

    @Override
    public void writeSnapshot(long version, String valuesJson) {
        try {
            redisTemplate.opsForValue().set(
                    properties.getRedisSnapshotKeyPrefix() + version,
                    valuesJson,
                    properties.getRedisSnapshotTtl());
            redisTemplate.opsForValue().set(properties.getRedisVersionKey(), String.valueOf(version));
        } catch (Exception e) {
            log.warn("[GeneralSetting] 写 Redis 只读快照失败(不影响 DB 主流程), err={}", e.getMessage());
        }
    }
}
