package com.dsh.manager.service.report;

import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.enums.ReportType;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.exception.SessionNotFoundException;
import com.dsh.manager.service.cache.OnlineZSetService;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.log.ReportLogService;
import com.dsh.manager.service.session.SessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CLOSE 上报处理器。
 *
 * <p>主表更新 close_time/online_duration/exception_info/IP，status=CLOSED + 明细 insert(CLOSE)。
 * 会话不存在（未补建场景）返回 40401。Redis 加速：CLOSE 后删除会话缓存 + ZSet member。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CloseReportHandler implements ReportHandler {

    private final SessionService sessionService;
    private final ReportLogService reportLogService;
    private final SessionCacheService sessionCacheService;
    private final OnlineZSetService onlineZSetService;

    @Override
    public ReportType supports() {
        return ReportType.CLOSE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handle(ReportRequest req) {
        // 类型特定校验
        if (req.getCloseTime() == null) {
            throw new ParamValidateException("CLOSE 上报 closeTime 不能为空");
        }
        if (req.getOnlineDuration() == null) {
            throw new ParamValidateException("CLOSE 上报 onlineDuration 不能为空");
        }
        if (req.getOnlineDuration() < 0) {
            throw new ParamValidateException("onlineDuration 不能为负");
        }

        ClientSessionReport session = sessionService.findByClientLogin(req.getClientId(), req.getLoginTime());
        if (session == null) {
            throw new SessionNotFoundException("CLOSE 会话不存在: " + req.getClientId());
        }

        sessionService.updateOnClose(req);
        reportLogService.insertLog(req, session.getId(), ReportType.CLOSE);
        // Redis 加速：删除会话缓存 + ZSet member（cache-aside，写 DB 后清理）
        sessionCacheService.evictSession(session.getClientId(), session.getLoginTime());
        onlineZSetService.removeOnline(session.getClientId(), session.getLoginTime());
        log.debug("[CLOSE] clientId={}, loginTime={}, onlineDuration={}", req.getClientId(), req.getLoginTime(), req.getOnlineDuration());
    }
}
