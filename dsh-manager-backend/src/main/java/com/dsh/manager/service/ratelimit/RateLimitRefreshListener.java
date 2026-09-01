package com.dsh.manager.service.ratelimit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

/**
 * Redis 订阅者：收到限流规则刷新广播后即时重载本地缓存。
 *
 * <p>仅在 {@code redis.enabled=true} 时由 {@link RateLimitRedisConfig} 注册到频道；
 * 配合 {@link RateLimitRuleCache} 的 15s 定时兜底，保证集群内规则变更准实时生效、无需重启。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimitRefreshListener implements MessageListener {

    private final RateLimitRuleCache ruleCache;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        log.info("[RateLimit] 收到规则刷新广播, 立即重载");
        ruleCache.refresh();
    }
}
