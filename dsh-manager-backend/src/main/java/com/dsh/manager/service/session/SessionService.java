package com.dsh.manager.service.session;

import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.enums.SessionStatus;
import com.dsh.manager.repository.ClientSessionReportMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 会话主表 Service：upsert / 状态机 / 查询。
 *
 * <p>upsert 走 {@code INSERT ... ON DUPLICATE KEY UPDATE}（命中 {@code uk_client_login}），
 * 保证 {@code clientId + loginTime} 唯一，幂等。状态机：ONLINE → CLOSED / TIMEOUT。
 * 在线时长来源由 {@link OnlineDurationResolver} 按配置决定（默认服务端计算）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

    private final ClientSessionReportMapper sessionMapper;
    private final OnlineDurationResolver onlineDurationResolver;

    /**
     * LOGIN 上报：插入或更新基本信息，status=ONLINE，last_heartbeat_time=reportTime。
     *
     * @return 落库后含 id 的会话实体（供明细写入关联）
     */
    public ClientSessionReport upsertOnLogin(ReportRequest req) {
        ClientSessionReport entity = new ClientSessionReport();
        entity.setClientId(req.getClientId());
        entity.setApiKey(req.getApiKey());
        entity.setUserId(req.getUserId());
        entity.setUserName(req.getUserName());
        entity.setDepartment(req.getDepartment());
        entity.setTenantId(req.getTenantId());
        entity.setUserIp(req.getUserIp());
        entity.setClientVersion(req.getClientVersion());
        entity.setLoginTime(req.getLoginTime());
        entity.setOnlineDuration(onlineDurationResolver.resolve(req, req.getReportTime()));
        entity.setStatus(SessionStatus.ONLINE.name());
        entity.setLastHeartbeatTime(req.getReportTime());
        entity.setReportTime(req.getReportTime());

        sessionMapper.upsertOnLogin(entity);
        // ON DUPLICATE KEY UPDATE 主键不可靠，回查获取 id
        ClientSessionReport persisted = sessionMapper.selectByClientLogin(req.getClientId(), req.getLoginTime());
        if (persisted == null) {
            // 极端并发：插入后立即被清理，按异常处理
            throw new IllegalStateException("LOGIN upsert 后查不到会话: " + req.getClientId() + "#" + req.getLoginTime());
        }
        return persisted;
    }

    /**
     * HEARTBEAT 上报：更新 online_duration/last_heartbeat_time，IP 漂移刷新，status=ONLINE。
     *
     * @return 受影响行数；0 表示会话不存在
     */
    public int updateOnHeartbeat(ReportRequest req) {
        return sessionMapper.updateOnHeartbeat(
                req.getClientId(), req.getLoginTime(),
                onlineDurationResolver.resolve(req, req.getReportTime()),
                req.getReportTime(), req.getUserIp(), req.getClientVersion());
    }

    /**
     * CLOSE 上报：更新 close_time/online_duration/exception_info/IP，status=CLOSED。
     *
     * @return 受影响行数；0 表示会话不存在
     */
    public int updateOnClose(ReportRequest req) {
        return sessionMapper.updateOnClose(
                req.getClientId(), req.getLoginTime(),
                req.getCloseTime(),
                onlineDurationResolver.resolve(req, req.getCloseTime()),
                req.getExceptionInfo(), req.getUserIp(), req.getReportTime());
    }

    /**
     * 超时检测：置 status=TIMEOUT，close_time=last_heartbeat_time，
     * online_duration 按配置取服务端计算值或末次上报值。限定 status=ONLINE 防止重复置。
     */
    public int markTimeout(ClientSessionReport session) {
        LocalDateTime closeTime = session.getLastHeartbeatTime() != null
                ? session.getLastHeartbeatTime() : session.getReportTime();
        long onlineDuration = onlineDurationResolver.resolveOnTimeout(session, closeTime);
        return sessionMapper.updateTimeoutById(session.getId(), closeTime, onlineDuration);
    }

    /** 按 clientId + loginTime 查会话。 */
    public ClientSessionReport findByClientLogin(String clientId, LocalDateTime loginTime) {
        return sessionMapper.selectByClientLogin(clientId, loginTime);
    }

    /**
     * 查询同一 clientId 下其他 loginTime 的 ONLINE 会话。
     *
     * <p>用于 LOGIN 收敛：客户端换 loginTime 重复登录时，旧会话仍为 ONLINE 会造成重复在线。
     */
    public List<ClientSessionReport> findOtherOnlineSessions(String clientId, LocalDateTime loginTime) {
        return sessionMapper.selectOtherOnlineSessions(clientId, loginTime);
    }

    /** 超时检测：查询 status=ONLINE 且 last_heartbeat_time < threshold 的会话（命中 idx_status_heartbeat）。 */
    public List<ClientSessionReport> findTimeoutSessions(LocalDateTime threshold) {
        return sessionMapper.selectTimeoutSessions(threshold);
    }
}
