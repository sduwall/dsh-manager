package com.dsh.manager.service.report;

import com.dsh.manager.common.IpUtils;
import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.enums.ReportType;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.service.cache.OnlineZSetService;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.log.ReportLogService;
import com.dsh.manager.service.session.SessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * LOGIN 上报处理器。
 *
 * <p>主表 upsert（status=ONLINE，last_heartbeat_time=reportTime）+ 明细 insert(LOGIN) + Redis 加速（写会话缓存 + ZSet）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginReportHandler implements ReportHandler {

    private final SessionService sessionService;
    private final ReportLogService reportLogService;
    private final SessionCacheService sessionCacheService;
    private final OnlineZSetService onlineZSetService;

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
        log.debug("[LOGIN] clientId={}, loginTime={}, sessionId={}", req.getClientId(), req.getLoginTime(), session.getId());
    }
}
