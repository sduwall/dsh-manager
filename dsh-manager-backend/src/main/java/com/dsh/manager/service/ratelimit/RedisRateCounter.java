package com.dsh.manager.service.ratelimit;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Redis 原子固定窗口计数器（集群一致，首选）。
 *
 * <p>使用 Lua 脚本保证「自增 + 设置过期」原子执行，规避先 COUNT 再写导致的竞态；
 * 脚本返回 0 表示放行（实际计数已自增），返回 &gt;limit 的计数表示触发限流。
 *
 * <p>Redis 运行期异常统一降级为「放行」(fail-open)，避免限流组件故障阻塞全部流量。
 */
@Slf4j
@Component
@Primary
@ConditionalOnPropertyExists
public class RedisRateCounter implements RateCounter {

    private static final String LUA =
            "local c = redis.call('incr', KEYS[1])\n" +
            "if c == 1 then redis.call('expire', KEYS[1], ARGV[1]) end\n" +
            "if c > tonumber(ARGV[2]) then return c end\n" +
            "return 0\n";

    private final RedisScript<Long> script = new DefaultRedisScript<>(LUA, Long.class);
    private final StringRedisTemplate redisTemplate;

    public RedisRateCounter(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public boolean tryAcquire(String key, int windowSeconds, int limit) {
        try {
            Long res = redisTemplate.execute(script, List.of(key),
                    String.valueOf(windowSeconds), String.valueOf(limit));
            long count = res == null ? 0L : res;
            return count <= limit;
        } catch (Exception e) {
            log.warn("[RateLimit] Redis 计数失败(降级放行), key={}, err={}", key, e.getMessage());
            return true;
        }
    }
}
