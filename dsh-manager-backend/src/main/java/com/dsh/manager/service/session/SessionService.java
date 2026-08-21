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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

    private final ClientSessionReportMapper sessionMapper;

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
        entity.setOnlineDuration(req.getOnlineDuration() == null ? 0L : req.getOnlineDuration());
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
                req.getOnlineDuration() == null ? 0L : req.getOnlineDuration(),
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
                req.getOnlineDuration() == null ? 0L : req.getOnlineDuration(),
                req.getExceptionInfo(), req.getUserIp(), req.getReportTime());
    }

    /**
     * 超时检测：置 status=TIMEOUT，close_time=last_heartbeat_time，online_duration=末次心跳值。
     * 限定 status=ONLINE 防止重复置。
     */
    public int markTimeout(ClientSessionReport session) {
        LocalDateTime closeTime = session.getLastHeartbeatTime() != null
                ? session.getLastHeartbeatTime() : session.getReportTime();
        long onlineDuration = session.getOnlineDuration() == null ? 0L : session.getOnlineDuration();
        return sessionMapper.updateTimeoutById(session.getId(), closeTime, onlineDuration);
    }

    /** 按 clientId + loginTime 查会话。 */
    public ClientSessionReport findByClientLogin(String clientId, LocalDateTime loginTime) {
        return sessionMapper.selectByClientLogin(clientId, loginTime);
    }

    /** 超时检测：查询 status=ONLINE 且 last_heartbeat_time < threshold 的会话（命中 idx_status_heartbeat）。 */
    public List<ClientSessionReport> findTimeoutSessions(LocalDateTime threshold) {
        return sessionMapper.selectTimeoutSessions(threshold);
    }
}
