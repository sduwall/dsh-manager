package com.dsh.manager.service.ratelimit;

/**
 * 限流计数器抽象：对给定 key 在固定窗口内计数，判断是否放行。
 *
 * <p>实现（按装配优先级，仅一个生效）：
 * <ul>
 *   <li>{@link RedisRateCounter}：Redis 原子 Lua 脚本，集群一致（首选，
 *       {@code redis.enabled=true} 时装配）。</li>
 *   <li>{@link DbRateCounter}：基于数据库的固定窗口计数，集群一致
 *       （{@code @ConditionalOnMissingBean} 兜底，Redis 关闭时自动启用）。</li>
 * </ul>
 */
public interface RateCounter {

    /**
     * 尝试获取一个配额。
     *
     * @param key          限流键（规则ID + 维度值）
     * @param windowSeconds 窗口秒数
     * @param limit        窗口内最大允许次数
     * @return true 放行；false 触发限流
     */
    boolean tryAcquire(String key, int windowSeconds, int limit);
}
