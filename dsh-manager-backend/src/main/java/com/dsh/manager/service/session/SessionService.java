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
 * 保证 {@code clientId + loginTime} 唯一，幂等。状态机：ONLINE → CLOSED / TIMEOUT / SUPERSEDED。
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
     * <p>身份字段（user_id / user_name / tenant_id / department）<b>首次写入优先</b>：
     * 入参为空不覆盖已有值；入参非空且与已有值冲突则打 warning 日志并保留首次写入值，
     * 避免后续事件（如心跳补建、重复登录）携带空/错误身份把已落库的好数据抹掉。
     * 在线时长 / 心跳时间 / 关闭时间等生命周期字段按事件每次重算，不在此保护范围内。
     *
     * @return 落库后含 id 的会话实体（供明细写入关联）
     */
    public ClientSessionReport upsertOnLogin(ReportRequest req) {
        // 先查已有会话：决定是否走「插入」还是「合并更新」
        ClientSessionReport existing = sessionMapper.selectByClientLogin(req.getClientId(), req.getLoginTime());
        boolean isNew = existing == null;

        ClientSessionReport entity = new ClientSessionReport();
        entity.setClientId(req.getClientId());
        entity.setApiKey(req.getApiKey());
        entity.setUserId(mergeProfile(req.getUserId(), isNew ? null : existing.getUserId(), "user_id", req));
        entity.setUserName(mergeProfile(req.getUserName(), isNew ? null : existing.getUserName(), "user_name", req));
        entity.setDepartment(mergeProfile(req.getDepartment(), isNew ? null : existing.getDepartment(), "department", req));
        entity.setTenantId(mergeProfile(req.getTenantId(), isNew ? null : existing.getTenantId(), "tenant_id", req));
        entity.setUserIp(req.getUserIp());
        entity.setClientVersion(req.getClientVersion());
        entity.setLoginTime(req.getLoginTime());
        entity.setOnlineDuration(onlineDurationResolver.resolve(req, req.getReportTime()));
        entity.setStatus(SessionStatus.ONLINE.name());
        entity.setLastHeartbeatTime(req.getReportTime());
        entity.setReportTime(req.getReportTime());

        sessionMapper.upsertOnLogin(entity);
        // 插入路径需回查 id；重复登录路径直接复用合并前的 existing（id 不变）
        ClientSessionReport persisted = isNew
                ? sessionMapper.selectByClientLogin(req.getClientId(), req.getLoginTime())
                : existing;
        if (persisted == null) {
            // 极端并发：插入后立即被清理，按异常处理
            throw new IllegalStateException("LOGIN upsert 后查不到会话: " + req.getClientId() + "#" + req.getLoginTime());
        }
        return persisted;
    }

    /**
     * 身份字段合并策略（首次写入优先）。
     *
     * <ul>
     *   <li>入参为空 → 保留已有值（不覆盖）；</li>
     *   <li>已有值为空 → 采用入参；</li>
     *   <li>两者都非空且相等 → 采用入参（无副作用）；</li>
     *   <li>两者都非空且不同 → 打 warning 并<b>保留首次写入值</b>（不覆盖），交由运维排查数据不一致。</li>
     * </ul>
     */
    private String mergeProfile(String incoming, String existing, String field, ReportRequest req) {
        if (isBlank(incoming)) {
            return existing;
        }
        if (isBlank(existing)) {
            return incoming;
        }
        if (incoming.equals(existing)) {
            return incoming;
        }
        log.warn("[SESSION] 会话身份字段不一致，保留首次写入值 clientId={} loginTime={} field={} firstWrite='{}' incoming='{}'",
                req.getClientId(), req.getLoginTime(), field, existing, incoming);
        return existing;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /** 任一身份字段非空即视为「携带身份」，需要走合并逻辑。 */
    private static boolean hasAnyProfile(String... vals) {
        for (String v : vals) {
            if (!isBlank(v)) return true;
        }
        return false;
    }

    /**
     * HEARTBEAT 上报：更新 online_duration/last_heartbeat_time，IP 漂移刷新，status=ONLINE。
     *
     * <p>若上报携带身份字段（user_id/user_name/department/tenant_id），按「首次写入优先」补更新：
     * 库内为空则补入；已有非空且与入参冲突则打 warning 日志并保留首次写入值，不覆盖好数据。
     * 仅当上报确实携带身份字段时才多查一次 {@code selectByClientLogin}（命中唯一索引，开销极小），
     * 避免给无身份的心跳额外增加查询压力。
     *
     * @return 受影响行数；0 表示会话不存在
     */
    public int updateOnHeartbeat(ReportRequest req) {
        String userId = req.getUserId();
        String userName = req.getUserName();
        String department = req.getDepartment();
        String tenantId = req.getTenantId();
        if (hasAnyProfile(userId, userName, department, tenantId)) {
            ClientSessionReport existing = sessionMapper.selectByClientLogin(req.getClientId(), req.getLoginTime());
            if (existing != null) {
                userId = mergeProfile(userId, existing.getUserId(), "user_id", req);
                userName = mergeProfile(userName, existing.getUserName(), "user_name", req);
                department = mergeProfile(department, existing.getDepartment(), "department", req);
                tenantId = mergeProfile(tenantId, existing.getTenantId(), "tenant_id", req);
            }
        }
        return sessionMapper.updateOnHeartbeat(
                req.getClientId(), req.getLoginTime(),
                onlineDurationResolver.resolve(req, req.getReportTime()),
                req.getReportTime(), req.getUserIp(), req.getClientVersion(),
                userId, userName, department, tenantId);
    }

    /**
     * CLOSE 上报：更新 close_time/online_duration/exception_info/IP，status=CLOSED。
     *
     * <p>身份字段补更新规则与 {@link #updateOnHeartbeat} 一致（首次写入优先）。
     *
     * @return 受影响行数；0 表示会话不存在
     */
    public int updateOnClose(ReportRequest req) {
        String userId = req.getUserId();
        String userName = req.getUserName();
        String department = req.getDepartment();
        String tenantId = req.getTenantId();
        if (hasAnyProfile(userId, userName, department, tenantId)) {
            ClientSessionReport existing = sessionMapper.selectByClientLogin(req.getClientId(), req.getLoginTime());
            if (existing != null) {
                userId = mergeProfile(userId, existing.getUserId(), "user_id", req);
                userName = mergeProfile(userName, existing.getUserName(), "user_name", req);
                department = mergeProfile(department, existing.getDepartment(), "department", req);
                tenantId = mergeProfile(tenantId, existing.getTenantId(), "tenant_id", req);
            }
        }
        return sessionMapper.updateOnClose(
                req.getClientId(), req.getLoginTime(),
                req.getCloseTime(),
                onlineDurationResolver.resolve(req, req.getCloseTime()),
                req.getExceptionInfo(), req.getUserIp(), req.getReportTime(),
                userId, userName, department, tenantId);
    }

    /**
     * 心跳超时兜底：置 status=TIMEOUT，close_time=last_heartbeat_time。
     * 语义为「异常离线」，仅由 {@code TimeoutDetectionScheduler} 调用。
     */
    public int markTimeout(ClientSessionReport session) {
        return markEnded(session, SessionStatus.TIMEOUT);
    }

    /**
     * 新会话接续：置 status=SUPERSEDED，close_time=last_heartbeat_time。
     * 语义为「同客户端重启后由新 LOGIN 接管」，不是异常，由 {@code LoginReportHandler} 收敛旧会话时调用。
     */
    public int markSuperseded(ClientSessionReport session) {
        return markEnded(session, SessionStatus.SUPERSEDED);
    }

    /**
     * 结束会话的公共实现：close_time 取末次心跳（无则取上报时间），
     * online_duration 按配置取服务端计算值或末次上报值。限定 status=ONLINE 防止重复置。
     */
    private int markEnded(ClientSessionReport session, SessionStatus status) {
        LocalDateTime closeTime = session.getLastHeartbeatTime() != null
                ? session.getLastHeartbeatTime() : session.getReportTime();
        long onlineDuration = onlineDurationResolver.resolveOnTimeout(session, closeTime);
        return sessionMapper.updateEndedById(session.getId(), status.name(), closeTime, onlineDuration);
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
