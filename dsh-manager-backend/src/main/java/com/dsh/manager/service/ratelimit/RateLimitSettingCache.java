package com.dsh.manager.service.ratelimit;

import com.dsh.manager.config.RateLimitProperties;
import com.dsh.manager.domain.entity.GlobalRateLimitSetting;
import com.dsh.manager.repository.GlobalRateLimitSettingMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;

/**
 * 限流兜底设置缓存：DB 唯一真实源 → 内存快照，供 {@link DelegatingRateCounter} 无锁读取。
 *
 * <p>性能要点（用户关注「保存到数据库后性能不能差」）：
 * <ul>
 *   <li><b>每请求零 DB / 零 Redis 开销</b>：拦截器计数是读本内存 {@code volatile} 快照，O(1)；</li>
 *   <li><b>写极少</b>：仅管理员在前端改兜底设置才写一行，属低频管理操作；</li>
 *   <li><b>传播即时且不打 DB</b>：管理端写后 {@link #broadcastRefresh()} 经 Redis 频道广播，
 *       其余实例 {@link RateLimitSettingRefreshListener} 收到即重载；</li>
 *   <li><b>兜底最终一致</b>：{@code @Scheduled} 轮询单行（{@code SELECT ... WHERE id=1}），
 *       周期由 {@code dsh.rate-limit.refresh-interval} 配置（默认 2m），
 *       即使 Redis 关闭（无广播）也能在一个周期内自动对齐，且不增加任何请求路径开销。</li>
 * </ul>
 */
@Slf4j
@Service
public class RateLimitSettingCache {

    /** 单行配置固定主键。 */
    public static final long SETTING_ID = 1L;

    private final GlobalRateLimitSettingMapper mapper;
    private final RateLimitProperties properties;

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    /** 当前生效设置的内存快照（null 仅出现在 DB 完全不可用且建行失败的极端场景）。 */
    private volatile GlobalRateLimitSetting setting;

    public RateLimitSettingCache(GlobalRateLimitSettingMapper mapper, RateLimitProperties properties) {
        this.mapper = mapper;
        this.properties = properties;
    }

    @PostConstruct
    public void init() {
        ensureRow();
        refresh();
    }

    /** 首次启动若设置行不存在，用 yaml 默认值(seed)写入一行（id=1）。集群并发由 PK 仲裁。 */
    private void ensureRow() {
        try {
            if (mapper.selectById(SETTING_ID) == null) {
                GlobalRateLimitSetting def = new GlobalRateLimitSetting();
                def.setId(SETTING_ID);
                def.setFallback(properties.getFallback().name());
                def.setNodeCount(properties.getNodeCount());
                mapper.insert(def);
                log.info("[RateLimit] 初始化兜底设置行 id=1, fallback={}, nodeCount={}",
                        def.getFallback(), def.getNodeCount());
            }
        } catch (DuplicateKeyException e) {
            // 集群并发启动多实例同时建行：PK 冲突由后到者吞掉，刷新时取已存在行
            log.debug("[RateLimit] 兜底设置行已存在(并发建行冲突), 忽略");
        } catch (Exception e) {
            log.warn("[RateLimit] 初始化兜底设置行失败(将在刷新时重试), err={}", e.getMessage());
        }
    }

    /** 从 DB 重新加载设置行（异常时保留旧值）。 */
    @Scheduled(fixedDelayString = "#{@rateLimitProperties.refreshInterval.toMillis()}")
    public void refresh() {
        try {
            GlobalRateLimitSetting s = mapper.selectById(SETTING_ID);
            if (s != null) {
                setting = s;
                log.info("[RateLimit] 加载兜底设置 fallback={}, nodeCount={}", s.getFallback(), s.getNodeCount());
            } else {
                log.warn("[RateLimit] 兜底设置行不存在, 暂用 yaml 默认值");
            }
        } catch (Exception e) {
            log.warn("[RateLimit] 刷新兜底设置失败(保留旧值), err={}", e.getMessage());
        }
    }

    /** 当前生效设置（内存快照，读零开销）。 */
    public GlobalRateLimitSetting get() {
        return setting;
    }

    /** 广播刷新（Redis 可用时通知其他实例即时重载；不可用则依赖 15s 定时兜底）。 */
    public void broadcastRefresh() {
        if (redisTemplate != null) {
            try {
                redisTemplate.convertAndSend(properties.getSettingChannel(), "1");
            } catch (Exception e) {
                log.warn("[RateLimit] 广播兜底设置刷新失败(等待TTL兜底), err={}", e.getMessage());
            }
        }
    }
}
