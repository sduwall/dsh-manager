package com.dsh.manager.service.ratelimit;

import com.dsh.manager.repository.ApiRateLimitCounterMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 基于数据库的限流计数器（Redis 不可用时的兜底实现，{@code @ConditionalOnMissingBean} 生效）。
 *
 * <p>当且仅当 {@link RedisRateCounter}（{@code redis.enabled=true} 时装配）不存在时才创建，
 * 因此与「内网部分环境关闭 Redis」的需求天然契合：redis.enabled=false → 自动走 DB 计数，
 * 集群多实例共享同一张计数表，保持一致性。
 *
 * <p>固定窗口：以 {@code (scope_key, bucket_start)} 为主键，使用
 * {@code INSERT ... ON DUPLICATE KEY UPDATE cnt=cnt+1} 原子自增（InnoDB 行锁保证并发正确），
 * 再由 {@link ApiRateLimitCounterMapper#selectCount} 读取当前窗口计数。
 *
 * <p>DB 运行期异常统一降级为「放行」(fail-open)，避免限流组件故障阻塞全部流量。
 */
@Slf4j
@Component
@ConditionalOnMissingBean(RateCounter.class)
public class DbRateCounter implements RateCounter {

    private final ApiRateLimitCounterMapper counterMapper;

    public DbRateCounter(ApiRateLimitCounterMapper counterMapper) {
        this.counterMapper = counterMapper;
    }

    @Override
    public boolean tryAcquire(String key, int windowSeconds, int limit) {
        try {
            long nowSec = System.currentTimeMillis() / 1000L;
            long bucketStart = (nowSec / windowSeconds) * windowSeconds;
            counterMapper.increment(key, bucketStart, windowSeconds);
            int count = counterMapper.selectCount(key, bucketStart);
            return count <= limit;
        } catch (Exception e) {
            log.warn("[RateLimit] DB 计数失败(降级放行), key={}, err={}", key, e.getMessage());
            return true;
        }
    }

    /**
     * 定时清理已完全过期的窗口计数（窗口右边界 + 60s 余量之前的数据）。
     * 仅当本 Bean 被创建（即 Redis 关闭）时才运行，避免无谓的定时任务。
     */
    @Scheduled(fixedDelay = 5 * 60_000L)
    public void cleanup() {
        try {
            long threshold = System.currentTimeMillis() / 1000L - 60L;
            int removed = counterMapper.deleteExpired(threshold);
            if (removed > 0) {
                log.debug("[RateLimit] 清理过期限流计数 {} 条", removed);
            }
        } catch (Exception e) {
            log.warn("[RateLimit] 清理过期限流计数失败(下轮重试), err={}", e.getMessage());
        }
    }
}
