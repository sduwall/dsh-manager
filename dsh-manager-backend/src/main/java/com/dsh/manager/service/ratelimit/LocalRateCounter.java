package com.dsh.manager.service.ratelimit;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 进程内内存限流计数器（Redis 不可用且 {@code dsh.rate-limit.fallback=LOCAL} 时启用）。
 *
 * <p>零延迟、不依赖任何外部存储；Redis 挂了限流自身永远不会成为故障点。
 * 由于每节点独立计数，单机限额 = ceil(规则总量 / {@code nodeCount})，使集群整体限额
 * 近似等于规则配置的总量（误差随节点数分摊，差距很小）。
 *
 * <p>固定窗口：以 {@code (key, bucketStart)} 为维度，用 {@link AtomicLong} + 窗口切换计数。
 * 本实现为单节点视角，不保证集群严格全局唯一（符合项目「全局唯一非强诉求」的定位）。
 *
 * <p>运行期异常统一降级为「放行」(fail-open)，避免限流组件故障阻塞全部流量。
 */
@Slf4j
@Component
public class LocalRateCounter implements RateCounter {

    /** 单节点机器数（&ge;1），用于把全局总量分摊到本节点；运行时可由设置覆盖。 */
    private int nodeCount = 1;

    /** key -> 窗口起始秒 -> 计数。 */
    private final Map<String, Bucket> counters = new ConcurrentHashMap<>();

    /** 组件扫描用：默认单机（nodeCount=1）。运行时 node-count 取自 DB 设置。 */
    public LocalRateCounter() {
    }

    /** 单测 / 显式构造：指定集群机器数。 */
    public LocalRateCounter(int nodeCount) {
        this.nodeCount = nodeCount <= 0 ? 1 : nodeCount;
        if (nodeCount <= 0) {
            log.warn("[RateLimit] node-count 配置非法({})，已按 1 处理（本地兜底将≈全局总量）", nodeCount);
        }
    }

    @Override
    public boolean tryAcquire(String key, int windowSeconds, int limit) {
        // 默认用构造/实例的 nodeCount；运行时动态参数见 tryAcquire(key, windowSeconds, limit, nodeCount)
        return tryAcquire(key, windowSeconds, limit, nodeCount);
    }

    /** 按给定集群机器数分摊限额的计数（{@link DelegatingRateCounter} 运行时调用）。 */
    public boolean tryAcquire(String key, int windowSeconds, int limit, int nodeCount) {
        // 把规则总量分摊到单节点：单机限额 = ceil(总量 / 机器数)，至少 1
        int n = nodeCount <= 0 ? 1 : nodeCount;
        int perNodeLimit = Math.max(1, (int) Math.ceil((double) limit / n));
        try {
            long nowSec = System.currentTimeMillis() / 1000L;
            long bucketStart = (nowSec / windowSeconds) * windowSeconds;
            Bucket bucket = counters.computeIfAbsent(key, k -> new Bucket());
            long count = bucket.increment(bucketStart, perNodeLimit);
            return count <= perNodeLimit;
        } catch (Exception e) {
            log.warn("[RateLimit] 本地计数失败(降级放行), key={}, err={}", key, e.getMessage());
            return true;
        }
    }

    /** 窗口计数桶：记录当前窗口起始与计数，跨窗口时原子重置。 */
    private static final class Bucket {
        private volatile long currentBucket = -1L;
        private final AtomicLong count = new AtomicLong(0L);

        long increment(long bucketStart, int limit) {
            if (bucketStart != currentBucket) {
                // 窗口切换：仅在确实切换时才重置，避免并发下丢失计数
                synchronized (this) {
                    if (bucketStart != currentBucket) {
                        currentBucket = bucketStart;
                        count.set(0L);
                    }
                }
            }
            return count.incrementAndGet();
        }
    }
}
