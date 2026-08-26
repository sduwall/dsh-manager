package com.dsh.manager.service.report;

import com.dsh.manager.common.IpUtils;
import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.enums.ReportType;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.service.cache.OnlineZSetService;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.log.ReportLogService;
import com.dsh.manager.service.session.OnlineDurationResolver;
import com.dsh.manager.service.session.SessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * LOGIN 上报处理器。
 *
 * <p>主表 upsert（status=ONLINE，last_heartbeat_time=reportTime）+ 明细 insert(LOGIN) + Redis 加速（写会话缓存 + ZSet）。
 * 同时收敛同一 clientId 下其他 loginTime 的 ONLINE 会话，保证单客户端只有一条在线记录。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginReportHandler implements ReportHandler {

    private final SessionService sessionService;
    private final ReportLogService reportLogService;
    private final SessionCacheService sessionCacheService;
    private final OnlineZSetService onlineZSetService;
    private final OnlineDurationResolver onlineDurationResolver;

    @Override
    public ReportType supports() {
        return ReportType.LOGIN;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handle(ReportRequest req) {
        // 类型特定校验
        if (req.getUserIp() == null || req.getUserIp().isBlank()) {
            throw new ParamValidateException("LOGIN 上报 userIp 不能为空");
        }
        if (!IpUtils.isValid(req.getUserIp())) {
            throw new ParamValidateException("userIp 格式非法（需 IPv4/IPv6）");
        }
        if (req.getClientVersion() == null || req.getClientVersion().isBlank()) {
            throw new ParamValidateException("LOGIN 上报 clientVersion 不能为空");
        }

        ClientSessionReport session = sessionService.upsertOnLogin(req);
        reportLogService.insertLog(req, session.getId(), ReportType.LOGIN);
        // Redis 加速：写会话缓存 + 在线 ZSet（cache-aside，写 DB 后更新）
        sessionCacheService.putSession(session);
        onlineZSetService.addOnline(session.getClientId(), session.getLoginTime(), session.getLastHeartbeatTime());
        // 同一客户端换 loginTime 重复登录：收敛旧的 ONLINE 会话，避免同时在线多条
        closeStaleSessions(req.getClientId(), req.getLoginTime());
        log.debug("[LOGIN] clientId={}, loginTime={}, sessionId={}", req.getClientId(), req.getLoginTime(), session.getId());
    }

    /**
     * 关闭同一 clientId 下其他 loginTime 的 ONLINE 会话。
     *
     * <p>按 TIMEOUT 收敛（与超时兜底调度器同口径，仅提前触发）：
     * close_time 取末次心跳时间，写 TIMEOUT 明细，并清理旧会话的 Redis 缓存与 ZSet 成员。
     */
    private void closeStaleSessions(String clientId, LocalDateTime loginTime) {
        List<ClientSessionReport> staleSessions = sessionService.findOtherOnlineSessions(clientId, loginTime);
        for (ClientSessionReport stale : staleSessions) {
            if (sessionService.markTimeout(stale) == 0) {
                // 已被超时调度或 CLOSE 上报抢先处理，仅需清理 Redis 残留
                onlineZSetService.removeOnline(stale.getClientId(), stale.getLoginTime());
                sessionCacheService.evictSession(stale.getClientId(), stale.getLoginTime());
                continue;
            }
            LocalDateTime closeTime = stale.getLastHeartbeatTime() != null
                    ? stale.getLastHeartbeatTime() : stale.getReportTime();
            reportLogService.insertTimeoutLog(stale.getClientId(), stale.getLoginTime(), stale.getId(),
                    closeTime, onlineDurationResolver.resolveOnTimeout(stale, closeTime));
            onlineZSetService.removeOnline(stale.getClientId(), stale.getLoginTime());
            sessionCacheService.evictSession(stale.getClientId(), stale.getLoginTime());
            log.info("[LOGIN] 收敛重复在线会话 clientId={}, staleLoginTime={}, newLoginTime={}",
                    clientId, stale.getLoginTime(), loginTime);
        }
    }
}
