package com.dsh.manager.config;

import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import net.javacrumbs.shedlock.provider.redis.spring.RedisLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.util.Optional;

/**
 * 定时任务单实例锁配置（ShedLock）。
 *
 * <p>多实例部署时保证定时任务（超时检测 / 分区维护）单实例执行：
 * <ul>
 *   <li>{@code redis.enabled=true}：{@link RedisLockProvider}，锁存 Redis（与 Redis 加速层共用实例）。</li>
 *   <li>{@code redis.enabled=false}：NoOp {@link LockProvider}，不限制（单实例开发/小规模场景）。</li>
 * </ul>
 */
@Configuration
@EnableSchedulerLock(defaultLockAtMostFor = "10m")
public class SchedulerLockConfig {

    @Bean
    @ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "true")
    public LockProvider redisLockProvider(RedisConnectionFactory connectionFactory) {
        return new RedisLockProvider(connectionFactory);
    }

    @Bean
    @ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "false", matchIfMissing = true)
    public LockProvider noOpLockProvider() {
        return new NoOpLockProvider();
    }

    /** 单实例场景的空锁提供者：总是返回已持有锁，不限制执行。 */
    static class NoOpLockProvider implements LockProvider {

        private static final SimpleLock NOOP_LOCK = new SimpleLock() {
            @Override
            public void unlock() {
                // 无操作
            }
        };

        @Override
        public Optional<SimpleLock> lock(LockConfiguration lockConfiguration) {
            return Optional.of(NOOP_LOCK);
        }
    }
}
