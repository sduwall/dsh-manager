package com.dsh.manager.service.cache;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Set;

/**
 * NoOp 在线 ZSet 实现（{@code redis.enabled=false}），超时扫描回退扫主表 status=ONLINE。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpOnlineZSetService implements OnlineZSetService {

    @Override
    public void addOnline(String clientId, LocalDateTime loginTime, LocalDateTime lastHeartbeat) {
        // 旁路 Redis
    }

    @Override
    public void removeOnline(String clientId, LocalDateTime loginTime) {
        // 旁路 Redis
    }

    @Override
    public Set<String> rangeByScore(long maxScore) {
        // 返回空，调用方回退扫主表 status=ONLINE
        return Collections.emptySet();
    }

    @Override
    public long countOnline() {
        // -1 表示调用方回退 DB count
        return -1L;
    }
}
