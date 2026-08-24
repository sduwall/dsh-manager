package com.dsh.manager.service.report;

import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.enums.HeartbeatDetailMode;
import com.dsh.manager.domain.enums.ReportType;
import com.dsh.manager.domain.enums.SessionStatus;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.exception.SessionNotFoundException;
import com.dsh.manager.service.cache.HeartbeatCounterService;
import com.dsh.manager.service.cache.OnlineZSetService;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.log.ReportLogService;
import com.dsh.manager.service.session.OnlineDurationResolver;
import com.dsh.manager.service.session.SessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * HEARTBEAT 上报处理器（含心跳早于登录补建容错）。
 *
 * <p>会话存在：更新 online_duration/last_heartbeat_time/IP 漂移刷新；
 * 会话不存在：{@code tolerant-heartbeat-before-login=true} 补建主表(ONLINE)，否则 40401。
 * 明细写入按 {@code heartbeat-detail-mode}（FULL/SAMPLED），采样判定见 T19。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HeartbeatReportHandler implements ReportHandler {

    private final SessionService sessionService;
    private final ReportLogService reportLogService;
    private final ClientReportProperties properties;
    private final SessionCacheService sessionCacheService;
    private final OnlineZSetService onlineZSetService;
    private final HeartbeatCounterService heartbeatCounterService;
    private final OnlineDurationResolver onlineDurationResolver;

    @Override
    public ReportType supports() {
        return ReportType.HEARTBEAT;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handle(ReportRequest req) {
        // 类型特定校验（onlineDuration 默认由服务端计算，仅当客户端携带时校验非负）
        if (req.getOnlineDuration() != null && req.getOnlineDuration() < 0) {
            throw new ParamValidateException("onlineDuration 不能为负");
        }
        if (req.getClientVersion() == null || req.getClientVersion().isBlank()) {
            throw new ParamValidateException("HEARTBEAT 上报 clientVersion 不能为空");
        }

        ClientSessionReport session = sessionService.findByClientLogin(req.getClientId(), req.getLoginTime());
        if (session == null) {
            if (!properties.isTolerantHeartbeatBeforeLogin()) {
                throw new SessionNotFoundException("HEARTBEAT 会话不存在且未启用补建: " + req.getClientId());
            }
            // 补建：按心跳携带信息 upsert 主表（status=ONLINE, last_heartbeat_time=reportTime, online_duration=上报值）
            log.info("[HEARTBEAT] 补建会话 clientId={}, loginTime={}", req.getClientId(), req.getLoginTime());
            session = sessionService.upsertOnLogin(req);
        } else {
            sessionService.updateOnHeartbeat(req);
            // 同步内存会话字段以更新缓存（镜像 DB 的 COALESCE 更新，避免回查 DB）
            session.setOnlineDuration(onlineDurationResolver.resolve(req, req.getReportTime()));
            session.setLastHeartbeatTime(req.getReportTime());
            session.setReportTime(req.getReportTime());
            session.setStatus(SessionStatus.ONLINE.name());
            if (req.getUserIp() != null) {
                session.setUserIp(req.getUserIp());
            }
            if (req.getClientVersion() != null) {
                session.setClientVersion(req.getClientVersion());
            }
        }

        // 心跳明细写入：FULL 全量；SAMPLED 采样（T19 实现采样判定，当前默认全写）
        if (shouldWriteHeartbeatDetail(session)) {
            reportLogService.insertLog(req, session.getId(), ReportType.HEARTBEAT);
        }
        // Redis 加速：更新会话缓存 + ZSet score（cache-aside，写 DB 后更新）
        sessionCacheService.putSession(session);
        onlineZSetService.addOnline(session.getClientId(), session.getLoginTime(), session.getLastHeartbeatTime());
        log.debug("[HEARTBEAT] clientId={}, loginTime={}, onlineDuration={}", req.getClientId(), req.getLoginTime(), session.getOnlineDuration());
    }

    /**
     * 心跳明细是否落库。FULL 全量；SAMPLED 基于服务端心跳序号取模（Redis INCR，比例精确防客户端作弊）；
     * Redis 关闭/故障回退会话哈希近似采样。
     */
    private boolean shouldWriteHeartbeatDetail(ClientSessionReport session) {
        if (properties.getHeartbeatDetailMode() == HeartbeatDetailMode.FULL) {
            return true;
        }
        int denominator = properties.sampleDenominator();
        if (denominator <= 0) {
            return true;
        }
        int numerator = Math.max(1, properties.sampleNumerator());
        // 服务端心跳序号取模（每次心跳递增，Redis 原子计数）
        long seq = heartbeatCounterService.increment(session.getClientId(), session.getLoginTime());
        if (seq >= 0) {
            return (seq % denominator) < numerator;
        }
        // Redis 不可用：回退会话哈希近似采样
        int mod = Math.floorMod(Objects.hash(session.getClientId(), session.getLoginTime()), denominator);
        return mod < numerator;
    }
}
