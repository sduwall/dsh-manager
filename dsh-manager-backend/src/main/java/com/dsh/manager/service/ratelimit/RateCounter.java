package com.dsh.manager.service.ratelimit;

/**
 * 限流计数器抽象：对给定 key 在固定窗口内计数，判断是否放行。
 *
 * <p>实际注入的是 {@link DelegatingRateCounter}（{@code @Primary}），它按请求运行时选择底层实现：
 * <ul>
 *   <li>{@link RedisRateCounter}：Redis 原子 Lua 脚本，集群一致（首选，
 *       {@code redis.enabled=true} 时装配）；</li>
 *   <li>{@link DbRateCounter}：数据库固定窗口计数，集群集中一致（Redis 不可用且
 *       设置 {@code fallback=DB} 时）；</li>
 *   <li>{@link LocalRateCounter}：进程内内存计数，零延迟、按设置中的 node-count 把总量分摊到单节点
 *       （Redis 不可用且设置 {@code fallback=LOCAL} 时）。</li>
 * </ul>
 *
 * <p>fallback / node-count 由 {@link GlobalRateLimitSetting}（{@code tbl_api_rate_limit_setting}）驱动，
 * 经前端实时修改落库，各实例由 {@link RateLimitSettingCache} 内存快照 + Redis 广播 + 15s 轮询感知。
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
