package com.dsh.manager.service.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * NoOp 心跳序号计数实现（{@code redis.enabled=false}），返回 -1 回退哈希近似采样。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpHeartbeatCounterService implements HeartbeatCounterService {

    @Override
    public long increment(String clientId, LocalDateTime loginTime) {
        return -1L;
    }
}
