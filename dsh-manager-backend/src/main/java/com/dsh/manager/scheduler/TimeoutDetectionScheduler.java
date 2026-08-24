package com.dsh.manager.scheduler;

import com.dsh.manager.config.ClientRedisProperties;
import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.service.cache.OnlineZSetService;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.log.ReportLogService;
import com.dsh.manager.service.session.OnlineDurationResolver;
import com.dsh.manager.service.session.SessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

/**
 * 超时检测定时任务（每 1 分钟）。
 *
 * <p>扫描 status=ONLINE 且 last_heartbeat_time &lt; now − threshold 的会话，置 TIMEOUT 并写明细。
 * <ul>
 *   <li>Redis 启用：{@code ZRANGEBYSCORE online:sessions (−∞, now−threshold)} 取超时成员，逐条校验后置超时。</li>
 *   <li>Redis 关闭：{@code SELECT ... WHERE status='ONLINE' AND last_heartbeat_time < threshold}（命中 idx_status_heartbeat）。</li>
 * </ul>
 * 置超时后写明细 {@code report_type=TIMEOUT}（服务端生成）并清理 Redis 会话缓存 + ZSet member。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TimeoutDetectionScheduler {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter MEMBER_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final SessionService sessionService;
    private final ReportLogService reportLogService;
    private final OnlineZSetService onlineZSetService;
    private final SessionCacheService sessionCacheService;
    private final ClientReportProperties properties;
    private final ClientRedisProperties redisProperties;
    private final OnlineDurationResolver onlineDurationResolver;

    /**
     * 超时检测，每 1 分钟执行（ShedLock 单实例锁，Redis 关闭时 NoOp 不限制）。
     */
    @Scheduled(fixedDelay = 60_000L)
    @SchedulerLock(name = "timeout-detection", lockAtMostFor = "5m")
    public void detectTimeout() {
        LocalDateTime now = LocalDateTime.now(ZONE);
        LocalDateTime threshold = now.minus(properties.getTimeoutThreshold());
        int count = 0;

        if (redisProperties.isEnabled()) {
            long maxScore = threshold.atZone(ZONE).toInstant().toEpochMilli();
            Set<String> members = onlineZSetService.rangeByScore(maxScore);
            for (String member : members) {
                count += handleRedisMember(member, threshold);
            }
        } else {
            List<ClientSessionReport> sessions = sessionService.findTimeoutSessions(threshold);
            for (ClientSessionReport session : sessions) {
                markTimeout(session);
                count++;
            }
        }

        if (count > 0) {
            log.info("[TimeoutDetection] 检测到 {} 个超时会话，已置为 TIMEOUT", count);
        }
    }

    /**
     * 处理 Redis ZSet 中的超时成员：校验会话状态后置超时，并清理 Redis。
     *
     * @return 实际标记超时的数量（0 或 1）
     */
    private int handleRedisMember(String member, LocalDateTime threshold) {
        String[] parts = parseMember(member);
        if (parts[1] == null) {
            log.warn("[TimeoutDetection] 无法解析 member: {}", member);
            return 0;
        }
        String clientId = parts[0];
        LocalDateTime loginTime = LocalDateTime.parse(parts[1], MEMBER_FMT);
        ClientSessionReport session = sessionService.findByClientLogin(clientId, loginTime);
        if (session == null) {
            log.warn("[TimeoutDetection] ZSet 成员对应的会话不存在(清理ZSet): {}", member);
            onlineZSetService.removeOnline(clientId, loginTime);
            return 0;
        }
        if (!"ONLINE".equals(session.getStatus())) {
            // 已被 CLOSE/TIMEOUT 处理，清理 ZSet 残留
            onlineZSetService.removeOnline(clientId, loginTime);
            return 0;
        }
        // double-check：心跳已刷新则跳过（避免 ZSet 扫描与心跳上报之间的竞态）
        if (session.getLastHeartbeatTime() != null && session.getLastHeartbeatTime().isAfter(threshold)) {
            return 0;
        }
        markTimeout(session);
        sessionCacheService.evictSession(clientId, loginTime);
        onlineZSetService.removeOnline(clientId, loginTime);
        return 1;
    }

    /**
     * 置会话为 TIMEOUT 并写明细。
     */
    private void markTimeout(ClientSessionReport session) {
        sessionService.markTimeout(session);
        LocalDateTime closeTime = session.getLastHeartbeatTime() != null
                ? session.getLastHeartbeatTime() : session.getReportTime();
        long onlineDuration = onlineDurationResolver.resolveOnTimeout(session, closeTime);
        reportLogService.insertTimeoutLog(session.getClientId(), session.getLoginTime(),
                session.getId(), closeTime, onlineDuration);
    }

    /** 解析 ZSet member={clientId}#{loginTime yyyyMMddHHmmss}。 */
    private static String[] parseMember(String member) {
        int idx = member.indexOf('#');
        if (idx < 0) {
            return new String[]{member, null};
        }
        return new String[]{member.substring(0, idx), member.substring(idx + 1)};
    }
}
