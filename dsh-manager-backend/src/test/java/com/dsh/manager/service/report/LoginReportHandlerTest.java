package com.dsh.manager.service.report;

import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.enums.ReportType;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.service.cache.OnlineZSetService;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.log.ReportLogService;
import com.dsh.manager.service.session.SessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * LOGIN 上报处理器测试：类型校验、主表 upsert、明细写入、Redis 缓存写入。
 */
@ExtendWith(MockitoExtension.class)
class LoginReportHandlerTest {

    @Mock
    private SessionService sessionService;
    @Mock
    private ReportLogService reportLogService;
    @Mock
    private SessionCacheService sessionCacheService;
    @Mock
    private OnlineZSetService onlineZSetService;
    @Mock
    private com.dsh.manager.service.session.OnlineDurationResolver onlineDurationResolver;

    @InjectMocks
    private LoginReportHandler handler;

    private ReportRequest validRequest() {
        ReportRequest req = new ReportRequest();
        req.setReportType(ReportType.LOGIN);
        req.setClientId("client-001");
        req.setUserIp("192.168.1.10");
        req.setClientVersion("1.2.0");
        req.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        req.setReportTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        return req;
    }

    @Test
    void supports_返回LOGIN() {
        assertThat(handler.supports()).isEqualTo(ReportType.LOGIN);
    }

    @Test
    void handle_缺userIp_抛40001() {
        ReportRequest req = validRequest();
        req.setUserIp(null);
        assertThatThrownBy(() -> handler.handle(req)).isInstanceOf(ParamValidateException.class);
        verify(sessionService, never()).upsertOnLogin(any());
    }

    @Test
    void handle_userIp非法_抛40001() {
        ReportRequest req = validRequest();
        req.setUserIp("not-an-ip");
        assertThatThrownBy(() -> handler.handle(req)).isInstanceOf(ParamValidateException.class);
    }

    @Test
    void handle_正常_写主表明细并更新缓存() {
        ClientSessionReport session = new ClientSessionReport();
        session.setId(1L);
        session.setClientId("client-001");
        session.setLoginTime(req().getLoginTime());
        session.setLastHeartbeatTime(req().getReportTime());
        when(sessionService.upsertOnLogin(any())).thenReturn(session);

        handler.handle(req());

        verify(reportLogService).insertLog(any(), any(), org.mockito.ArgumentMatchers.eq(ReportType.LOGIN));
        verify(sessionCacheService).putSession(session);
        verify(onlineZSetService).addOnline("client-001", session.getLoginTime(), session.getLastHeartbeatTime());
    }

    @Test
    void handle_同客户端换登录时间重复登录_收敛旧在线会话() {
        ClientSessionReport session = new ClientSessionReport();
        session.setId(2L);
        session.setClientId("client-001");
        session.setLoginTime(req().getLoginTime());
        session.setLastHeartbeatTime(req().getReportTime());
        when(sessionService.upsertOnLogin(any())).thenReturn(session);

        ClientSessionReport stale = new ClientSessionReport();
        stale.setId(1L);
        stale.setClientId("client-001");
        stale.setLoginTime(LocalDateTime.of(2026, 8, 20, 8, 0, 0));
        stale.setLastHeartbeatTime(LocalDateTime.of(2026, 8, 20, 8, 30, 0));
        when(sessionService.findOtherOnlineSessions("client-001", session.getLoginTime()))
                .thenReturn(java.util.List.of(stale));
        when(sessionService.markSuperseded(stale)).thenReturn(1);
        when(onlineDurationResolver.resolveOnTimeout(stale, stale.getLastHeartbeatTime())).thenReturn(1800L);

        handler.handle(req());

        // 收敛旧会话按 SUPERSEDED（被新会话接续），不能记成异常 TIMEOUT
        verify(sessionService).markSuperseded(stale);
        verify(sessionService, never()).markTimeout(any());
        verify(reportLogService).insertSupersededLog("client-001", stale.getLoginTime(), 1L,
                stale.getLastHeartbeatTime(), 1800L);
        verify(reportLogService, never()).insertTimeoutLog(any(), any(), any(), any(), any());
        verify(onlineZSetService).removeOnline("client-001", stale.getLoginTime());
        verify(sessionCacheService).evictSession("client-001", stale.getLoginTime());
    }

    @Test
    void handle_旧会话已被抢先关闭_只清理缓存不写明细() {
        ClientSessionReport session = new ClientSessionReport();
        session.setId(2L);
        session.setClientId("client-001");
        session.setLoginTime(req().getLoginTime());
        session.setLastHeartbeatTime(req().getReportTime());
        when(sessionService.upsertOnLogin(any())).thenReturn(session);

        ClientSessionReport stale = new ClientSessionReport();
        stale.setId(1L);
        stale.setClientId("client-001");
        stale.setLoginTime(LocalDateTime.of(2026, 8, 20, 8, 0, 0));
        when(sessionService.findOtherOnlineSessions("client-001", session.getLoginTime()))
                .thenReturn(java.util.List.of(stale));
        when(sessionService.markSuperseded(stale)).thenReturn(0);

        handler.handle(req());

        verify(reportLogService, never()).insertSupersededLog(any(), any(), any(), any(), any());
        verify(reportLogService, never()).insertTimeoutLog(any(), any(), any(), any(), any());
        verify(onlineZSetService).removeOnline("client-001", stale.getLoginTime());
        verify(sessionCacheService).evictSession("client-001", stale.getLoginTime());
    }

    private ReportRequest req() {
        ReportRequest req = validRequest();
        req.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        req.setReportTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        return req;
    }
}
