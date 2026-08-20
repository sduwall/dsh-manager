package com.dsh.manager.service.cache;

import com.dsh.manager.domain.entity.ClientSessionReport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * NoOp 会话缓存实现（{@code redis.enabled=false} 时启用），纯走 DB。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpSessionCacheService implements SessionCacheService {

    @Override
    public void putSession(ClientSessionReport session) {
        // 旁路 Redis，无操作
    }

    @Override
    public ClientSessionReport getSession(String clientId, LocalDateTime loginTime) {
        return null;
    }

    @Override
    public void evictSession(String clientId, LocalDateTime loginTime) {
        // 旁路 Redis，无操作
    }
}
