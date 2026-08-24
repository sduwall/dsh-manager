package com.dsh.manager.service.report;

import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.enums.HeartbeatDetailMode;
import com.dsh.manager.domain.enums.ReportType;
import com.dsh.manager.exception.SessionNotFoundException;
import com.dsh.manager.service.cache.HeartbeatCounterService;
import com.dsh.manager.service.cache.OnlineZSetService;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.log.ReportLogService;
import com.dsh.manager.service.session.OnlineDurationResolver;
import com.dsh.manager.service.session.SessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HEARTBEAT 上报处理器测试：补建容错、会话更新、FULL/SAMPLED 采样判定。
 */
@ExtendWith(MockitoExtension.class)
class HeartbeatReportHandlerTest {

    @Mock
    private SessionService sessionService;
    @Mock
    private ReportLogService reportLogService;
    @Mock
    private ClientReportProperties properties;
    @Mock
    private SessionCacheService sessionCacheService;
    @Mock
    private OnlineZSetService onlineZSetService;
    @Mock
    private HeartbeatCounterService heartbeatCounterService;
    /** 真实取值器，默认 online-duration-source=SERVER */
    @Spy
    private OnlineDurationResolver onlineDurationResolver = new OnlineDurationResolver(new ClientReportProperties());

    @InjectMocks
    private HeartbeatReportHandler handler;

    private ReportRequest request() {
        ReportRequest req = new ReportRequest();
        req.setReportType(ReportType.HEARTBEAT);
        req.setClientId("client-001");
        req.setClientVersion("1.2.0");
        req.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        req.setReportTime(LocalDateTime.of(2026, 8, 20, 9, 5, 0));
        req.setOnlineDuration(300L);
        return req;
    }

    private ClientSessionReport session() {
        ClientSessionReport s = new ClientSessionReport();
        s.setId(1L);
        s.setClientId("client-001");
        s.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        s.setStatus("ONLINE");
        return s;
    }

    @Test
    void handle_会话不存在且未启用补建_抛40401() {
        when(sessionService.findByClientLogin(any(), any())).thenReturn(null);
        when(properties.isTolerantHeartbeatBeforeLogin()).thenReturn(false);
        assertThatThrownBy(() -> handler.handle(request())).isInstanceOf(SessionNotFoundException.class);
    }

    @Test
    void handle_会话不存在启用补建_upsert补建并写缓存() {
        ClientSessionReport s = session();
        when(sessionService.findByClientLogin(any(), any())).thenReturn(null);
        when(properties.isTolerantHeartbeatBeforeLogin()).thenReturn(true);
        when(sessionService.upsertOnLogin(any())).thenReturn(s);
        when(properties.getHeartbeatDetailMode()).thenReturn(HeartbeatDetailMode.FULL);

        handler.handle(request());

        verify(sessionService).upsertOnLogin(any());
        verify(reportLogService).insertLog(any(), eq(1L), eq(ReportType.HEARTBEAT));
        verify(sessionCacheService).putSession(s);
        verify(onlineZSetService).addOnline("client-001", s.getLoginTime(), s.getLastHeartbeatTime());
    }

    @Test
    void handle_会话存在_更新心跳并同步缓存字段() {
        ClientSessionReport s = session();
        when(sessionService.findByClientLogin(any(), any())).thenReturn(s);
        when(properties.getHeartbeatDetailMode()).thenReturn(HeartbeatDetailMode.FULL);

        handler.handle(request());

        verify(sessionService).updateOnHeartbeat(any());
        org.assertj.core.api.Assertions.assertThat(s.getLastHeartbeatTime())
                .isEqualTo(LocalDateTime.of(2026, 8, 20, 9, 5, 0));
        verify(sessionCacheService).putSession(s);
    }

    @Test
    void handle_FULL模式_心跳明细落库() {
        when(sessionService.findByClientLogin(any(), any())).thenReturn(session());
        when(properties.getHeartbeatDetailMode()).thenReturn(HeartbeatDetailMode.FULL);
        handler.handle(request());
        verify(reportLogService).insertLog(any(), any(), eq(ReportType.HEARTBEAT));
    }

    @Test
    void handle_SAMPLED模式_按序号取模判定_序号3保留() {
        when(sessionService.findByClientLogin(any(), any())).thenReturn(session());
        when(properties.getHeartbeatDetailMode()).thenReturn(HeartbeatDetailMode.SAMPLED);
        when(properties.sampleDenominator()).thenReturn(3);
        when(properties.sampleNumerator()).thenReturn(1);
        // 3 % 3 = 0 < 1 → 保留
        when(heartbeatCounterService.increment("client-001", session().getLoginTime())).thenReturn(3L);

        handler.handle(request());
        verify(reportLogService).insertLog(any(), any(), eq(ReportType.HEARTBEAT));
    }

    @Test
    void handle_SAMPLED模式_序号1不保留() {
        when(sessionService.findByClientLogin(any(), any())).thenReturn(session());
        when(properties.getHeartbeatDetailMode()).thenReturn(HeartbeatDetailMode.SAMPLED);
        when(properties.sampleDenominator()).thenReturn(3);
        when(properties.sampleNumerator()).thenReturn(1);
        // 1 % 3 = 1 不小于 1 → 不保留
        when(heartbeatCounterService.increment(any(), any())).thenReturn(1L);

        handler.handle(request());
        verify(reportLogService, never()).insertLog(any(), any(), eq(ReportType.HEARTBEAT));
    }
}
