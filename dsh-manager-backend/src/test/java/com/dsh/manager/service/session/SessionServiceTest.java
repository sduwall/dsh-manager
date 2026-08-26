package com.dsh.manager.service.session;

import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.enums.OnlineDurationSource;
import com.dsh.manager.domain.enums.ReportType;
import com.dsh.manager.repository.ClientSessionReportMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 会话主表 Service 单元测试：upsert / 状态机 / 超时查询（默认服务端计算在线时长）。
 */
@ExtendWith(MockitoExtension.class)
class SessionServiceTest {

    @Mock
    private ClientSessionReportMapper mapper;

    private SessionService service;

    private ReportRequest request() {
        ReportRequest req = new ReportRequest();
        req.setReportType(ReportType.LOGIN);
        req.setClientId("client-001");
        req.setUserId("u-100");
        req.setUserName("张三");
        req.setDepartment("研发部");
        req.setTenantId("t-1");
        req.setUserIp("192.168.1.10");
        req.setClientVersion("1.2.0");
        req.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        req.setReportTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        return req;
    }

    private ClientSessionReport persisted(Long id) {
        ClientSessionReport s = new ClientSessionReport();
        s.setId(id);
        s.setClientId("client-001");
        s.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        s.setStatus("ONLINE");
        return s;
    }

    @BeforeEach
    void setUp() {
        // 默认配置：online-duration-source=SERVER
        service = new SessionService(mapper, new OnlineDurationResolver(new ClientReportProperties()));
    }

    @Test
    void upsertOnLogin_回查获取id() {
        when(mapper.selectByClientLogin(any(), any())).thenReturn(persisted(42L));
        ClientSessionReport result = service.upsertOnLogin(request());
        assertThat(result.getId()).isEqualTo(42L);
        verify(mapper).upsertOnLogin(any(ClientSessionReport.class));
    }

    @Test
    void upsertOnLogin_插入后查不到_抛异常() {
        when(mapper.selectByClientLogin(any(), any())).thenReturn(null);
        assertThatThrownBy(() -> service.upsertOnLogin(request()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void updateOnHeartbeat_委托mapper并透传行数() {
        when(mapper.updateOnHeartbeat(any(), any(), any(), any(), any(), any())).thenReturn(1);
        int rows = service.updateOnHeartbeat(request());
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void markTimeout_closeTime取末次心跳_时长服务端计算() {
        ClientSessionReport s = persisted(1L);
        s.setLastHeartbeatTime(LocalDateTime.of(2026, 8, 20, 9, 15, 0));
        // 09:00 → 09:15 = 900 秒
        when(mapper.updateTimeoutById(1L, s.getLastHeartbeatTime(), 900L)).thenReturn(1);
        int rows = service.markTimeout(s);
        assertThat(rows).isEqualTo(1);
        verify(mapper).updateTimeoutById(1L, s.getLastHeartbeatTime(), 900L);
    }

    @Test
    void markTimeout_CLIENT模式_沿用末次上报时长() {
        ClientReportProperties props = new ClientReportProperties();
        props.setOnlineDurationSource(OnlineDurationSource.CLIENT);
        SessionService clientModeService = new SessionService(mapper, new OnlineDurationResolver(props));

        ClientSessionReport s = persisted(1L);
        s.setLastHeartbeatTime(LocalDateTime.of(2026, 8, 20, 9, 15, 0));
        s.setOnlineDuration(600L);
        when(mapper.updateTimeoutById(1L, s.getLastHeartbeatTime(), 600L)).thenReturn(1);

        assertThat(clientModeService.markTimeout(s)).isEqualTo(1);
    }

    @Test
    void findTimeoutSessions_委托mapper() {
        when(mapper.selectTimeoutSessions(any())).thenReturn(List.of(persisted(1L)));
        List<ClientSessionReport> list = service.findTimeoutSessions(LocalDateTime.now());
        assertThat(list).hasSize(1);
    }

    @Test
    void findOtherOnlineSessions_委托mapper() {
        LocalDateTime loginTime = LocalDateTime.of(2026, 8, 20, 9, 0, 0);
        when(mapper.selectOtherOnlineSessions("client-001", loginTime)).thenReturn(List.of(persisted(1L)));
        assertThat(service.findOtherOnlineSessions("client-001", loginTime)).hasSize(1);
    }
}
