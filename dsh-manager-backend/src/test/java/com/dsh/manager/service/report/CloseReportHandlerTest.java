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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CLOSE 上报处理器测试：类型校验、状态更新、缓存清理、会话不存在 40401。
 */
@ExtendWith(MockitoExtension.class)
class CloseReportHandlerTest {

    @Mock
    private SessionService sessionService;
    @Mock
    private ReportLogService reportLogService;
    @Mock
    private SessionCacheService sessionCacheService;
    @Mock
    private OnlineZSetService onlineZSetService;

    @InjectMocks
    private CloseReportHandler handler;

    private ReportRequest request() {
        ReportRequest req = new ReportRequest();
        req.setReportType(ReportType.CLOSE);
        req.setClientId("client-001");
        req.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        req.setCloseTime(LocalDateTime.of(2026, 8, 20, 10, 0, 0));
        req.setReportTime(LocalDateTime.of(2026, 8, 20, 10, 0, 0));
        req.setOnlineDuration(3600L);
        return req;
    }

    private ClientSessionReport session() {
        ClientSessionReport s = new ClientSessionReport();
        s.setId(1L);
        s.setClientId("client-001");
        s.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        return s;
    }

    @Test
    void handle_缺closeTime_抛40001() {
        ReportRequest req = request();
        req.setCloseTime(null);
        assertThatThrownBy(() -> handler.handle(req)).isInstanceOf(ParamValidateException.class);
        verify(sessionService, never()).updateOnClose(any());
    }

    @Test
    void handle_会话不存在_抛40401() {
        when(sessionService.findByClientLogin(any(), any())).thenReturn(null);
        assertThatThrownBy(() -> handler.handle(request())).isInstanceOf(SessionNotFoundException.class);
    }

    @Test
    void handle_正常_更新状态写明细并清理缓存() {
        when(sessionService.findByClientLogin(any(), any())).thenReturn(session());
        handler.handle(request());
        verify(sessionService).updateOnClose(any());
        verify(reportLogService).insertLog(any(), eq(1L), eq(ReportType.CLOSE));
        verify(sessionCacheService).evictSession("client-001", session().getLoginTime());
        verify(onlineZSetService).removeOnline("client-001", session().getLoginTime());
    }
}
