package com.dsh.manager.service.ratelimit;

import com.dsh.manager.config.RateLimitProperties;
import com.dsh.manager.domain.entity.ApiRateLimitRule;
import com.dsh.manager.repository.ApiRateLimitRuleMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.AntPathMatcher;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 限流规则缓存：DB 唯一真实源 → 内存快照，供拦截器无锁读取。
 *
 * <p>刷新时机：
 * <ul>
 *   <li>启动加载（{@link PostConstruct}）；</li>
 *   <li>定时兜底（{@code @Scheduled} 周期由 {@code dsh.rate-limit.refresh-interval} 配置，
 *       默认 2m，保证集群最终一致，即使广播丢失）；</li>
 *   <li>管理端写操作后即时刷新本地 + {@link #broadcastRefresh()} 广播通知其他实例。</li>
 * </ul>
 *
 * <p>规则按「路径匹配串越长越优先」排序，使具体路径优先于 {@code **} 通配。
 */
@Slf4j
@Service
public class RateLimitRuleCache {

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private final ApiRateLimitRuleMapper mapper;
    private final RateLimitProperties properties;

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    private volatile List<ApiRateLimitRule> rules = Collections.emptyList();

    public RateLimitRuleCache(ApiRateLimitRuleMapper mapper, RateLimitProperties properties) {
        this.mapper = mapper;
        this.properties = properties;
    }

    @PostConstruct
    public void init() {
        refresh();
    }

    /** 从 DB 重新加载 enabled 规则（异常时保留旧值）。 */
    @Scheduled(fixedDelayString = "#{@rateLimitProperties.refreshInterval.toMillis()}")
    public void refresh() {
        try {
            List<ApiRateLimitRule> enabled = new ArrayList<>(mapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ApiRateLimitRule>()
                            .eq(ApiRateLimitRule::getEnabled, 1)));
            enabled.sort(Comparator.comparingInt((ApiRateLimitRule r) ->
                    r.getPathPattern() == null ? 0 : r.getPathPattern().length()).reversed());
            rules = enabled;
            log.info("[RateLimit] 加载限流规则 {} 条", enabled.size());
        } catch (Exception e) {
            log.warn("[RateLimit] 刷新限流规则失败(保留旧值), err={}", e.getMessage());
        }
    }

    /** 当前生效规则（已按优先级排序）。 */
    public List<ApiRateLimitRule> getRules() {
        return rules;
    }

    /** 按请求路径匹配第一条命中规则（rules 已排序，具体优先）。 */
    public ApiRateLimitRule match(String uri) {
        for (ApiRateLimitRule rule : rules) {
            if (rule.getPathPattern() != null && MATCHER.match(rule.getPathPattern(), uri)) {
                return rule;
            }
        }
        return null;
    }

    /** 广播刷新（Redis 可用时通知其他实例即时重载；不可用则依赖 15s 定时兜底）。 */
    public void broadcastRefresh() {
        if (redisTemplate != null) {
            try {
                redisTemplate.convertAndSend(properties.getRedisChannel(), "1");
            } catch (Exception e) {
                log.warn("[RateLimit] 广播刷新失败(等待TTL兜底), err={}", e.getMessage());
            }
        }
    }
}
