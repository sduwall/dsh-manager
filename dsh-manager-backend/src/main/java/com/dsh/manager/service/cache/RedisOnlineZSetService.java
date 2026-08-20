package com.dsh.manager.service.cache;

import com.dsh.manager.config.ClientRedisProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.Set;

/**
 * Redis 在线 ZSet 实现（{@code redis.enabled=true}）。
 *
 * <p>member={@code {clientId}#{loginTime}}，score=last_heartbeat_time 毫秒（Asia/Shanghai）。
 * 故障降级：操作失败记 WARN，返回空/默认值，不阻塞业务。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class RedisOnlineZSetService implements OnlineZSetService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final StringRedisTemplate redisTemplate;
    private final ClientRedisProperties redisProperties;

    @Override
    public void addOnline(String clientId, LocalDateTime loginTime, LocalDateTime lastHeartbeat) {
        try {
            String key = zsetKey();
            String member = buildMember(clientId, loginTime);
            double score = toMillis(lastHeartbeat);
            redisTemplate.opsForZSet().add(key, member, score);
        } catch (Exception e) {
            log.warn("[OnlineZSet] addOnline 失败(降级跳过) {}#{}, err={}", clientId, loginTime, e.getMessage());
        }
    }

    @Override
    public void removeOnline(String clientId, LocalDateTime loginTime) {
        try {
            redisTemplate.opsForZSet().remove(zsetKey(), buildMember(clientId, loginTime));
        } catch (Exception e) {
            log.warn("[OnlineZSet] removeOnline 失败(降级跳过) {}#{}, err={}", clientId, loginTime, e.getMessage());
        }
    }

    @Override
    public Set<String> rangeByScore(long maxScore) {
        try {
            Set<String> members = redisTemplate.opsForZSet().rangeByScore(zsetKey(), 0, maxScore);
            return members == null ? Collections.emptySet() : members;
        } catch (Exception e) {
            log.warn("[OnlineZSet] rangeByScore 失败(回退DB扫主表), err={}", e.getMessage());
            return Collections.emptySet();
        }
    }

    @Override
    public long countOnline() {
        try {
            Long size = redisTemplate.opsForZSet().size(zsetKey());
            return size == null ? -1L : size;
        } catch (Exception e) {
            log.warn("[OnlineZSet] countOnline 失败(回退DB), err={}", e.getMessage());
            return -1L;
        }
    }

    private String zsetKey() {
        return redisProperties.getKeyPrefix() + "online:sessions";
    }

    /** member = {clientId}#{loginTime yyyyMMddHHmmss}。 */
    static String buildMember(String clientId, LocalDateTime loginTime) {
        return clientId + "#" + loginTime.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
    }

    /** 解析 member 为 [clientId, loginTime]。 */
    static String[] parseMember(String member) {
        int idx = member.indexOf('#');
        if (idx < 0) {
            return new String[]{member, null};
        }
        return new String[]{member.substring(0, idx), member.substring(idx + 1)};
    }

    private static double toMillis(LocalDateTime time) {
        if (time == null) {
            return 0;
        }
        return time.atZone(ZONE).toInstant().toEpochMilli();
    }
}
