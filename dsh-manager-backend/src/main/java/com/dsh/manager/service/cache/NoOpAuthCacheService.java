package com.dsh.manager.service.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * NoOp 鉴权缓存实现（{@code redis.enabled=false} 时启用），每次回查。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpAuthCacheService implements AuthCacheService {

    @Override
    public AuthCacheEntry get(String apiKey) {
        return null; // 未命中，回查
    }

    @Override
    public void put(String apiKey, String clientId) {
        // 旁路 Redis
    }

    @Override
    public void putNegative(String apiKey) {
        // 旁路 Redis
    }
}
