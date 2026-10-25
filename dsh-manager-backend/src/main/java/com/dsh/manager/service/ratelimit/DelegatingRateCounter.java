package com.dsh.manager.service.ratelimit;

import com.dsh.manager.config.RateLimitProperties;
import com.dsh.manager.domain.entity.GlobalRateLimitSetting;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * 限流计数器调度器（{@code @Primary}，拦截器注入的实际实现）。
 *
 * <p>按请求运行时决定使用哪个底层计数器，使「Redis 不可用时的兜底类型」可由
 * {@link GlobalRateLimitSetting}（DB 驱动、前端可改）动态控制，而非启动期固化：
 * <ul>
 *   <li>{@link RedisRateCounter} 可用（{@code redis.enabled=true}）→ 始终优先走 Redis（集群一致、亚毫秒）；</li>
 *   <li>Redis 不可用 + 设置 {@code fallback=LOCAL} → {@link LocalRateCounter}（进程内内存，
 *       单机限额 = ceil(总量 / nodeCount)，nodeCount 取设置值）；</li>
 *   <li>Redis 不可用 + 设置 {@code fallback=DB}（默认）→ {@link DbRateCounter}（数据库集中计数）。</li>
 * </ul>
 *
 * <p>每请求仅做一次内存快照读取（{@link RateLimitSettingCache#get()}）与一次底层计数，
 * 不触碰设置表，因此「把 fallback/node-count 改为 DB 存储」对请求路径性能零影响。
 * 任一底层计数异常均 fail-open 放行。
 */
@Slf4j
@Component
@Primary
public class DelegatingRateCounter implements RateCounter {

    private final ObjectProvider<RedisRateCounter> redisProvider;
    private final DbRateCounter dbCounter;
    private final LocalRateCounter localCounter;
    private final RateLimitSettingCache settingCache;
    private final RateLimitProperties properties;

    public DelegatingRateCounter(ObjectProvider<RedisRateCounter> redisProvider,
                                 DbRateCounter dbCounter,
                                 LocalRateCounter localCounter,
                                 RateLimitSettingCache settingCache,
                                 RateLimitProperties properties) {
        this.redisProvider = redisProvider;
        this.dbCounter = dbCounter;
        this.localCounter = localCounter;
        this.settingCache = settingCache;
        this.properties = properties;
    }

    @Override
    public boolean tryAcquire(String key, int windowSeconds, int limit) {
        // 1) Redis 启用时优先走 Redis（集群一致、亚毫秒、无外部锁竞争）
        RedisRateCounter rc = redisProvider.getIfAvailable();
        if (rc != null) {
            return rc.tryAcquire(key, windowSeconds, limit);
        }
        // 2) Redis 不可用：依 DB 中的兜底设置动态选择
        GlobalRateLimitSetting s = settingCache.get();
        if (s != null && s.isLocal()) {
            int nodes = s.getNodeCount() != null ? s.getNodeCount() : properties.getNodeCount();
            return localCounter.tryAcquire(key, windowSeconds, limit, nodes);
        }
        return dbCounter.tryAcquire(key, windowSeconds, limit);
    }
}
