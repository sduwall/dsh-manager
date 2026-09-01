package com.dsh.manager.service.ratelimit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

/**
 * Redis 订阅者：收到兜底设置刷新广播后即时重载本地缓存。
 *
 * <p>仅在 {@code redis.enabled=true} 时由 {@link RateLimitRedisConfig} 注册到设置频道；
 * 配合 {@link RateLimitSettingCache} 的 15s 定时兜底，保证集群内兜底设置（fallback / node-count）
 * 变更准实时生效、无需重启。Redis 关闭时仅靠 15s 轮询对齐，请求路径零额外开销。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimitSettingRefreshListener implements MessageListener {

    private final RateLimitSettingCache settingCache;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        log.info("[RateLimit] 收到兜底设置刷新广播, 立即重载");
        settingCache.refresh();
    }
}
