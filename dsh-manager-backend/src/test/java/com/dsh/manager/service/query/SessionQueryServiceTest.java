package com.dsh.manager.service.query;

import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.entity.ClientSessionReportLog;
import com.dsh.manager.domain.vo.TimelineResult;
import com.dsh.manager.exception.SessionNotFoundException;
import com.dsh.manager.repository.ClientSessionReportLogMapper;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.session.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 会话明细查询测试：缓存优先、时序分页与截断、会话不存在 40401。
 */
@ExtendWith(MockitoExtension.class)
class SessionQueryServiceTest {

    @Mock
    private SessionService sessionService;
    @Mock
    private ClientSessionReportLogMapper logMapper;
    @Mock
    private SessionCacheService sessionCacheService;
    @Mock
    private ClientReportProperties properties;

    private SessionQueryService service;

    @BeforeEach
    void setUp() {
        service = new SessionQueryService(sessionService, logMapper, sessionCacheService, properties);
    }

    private ClientSessionReport session() {
        ClientSessionReport s = new ClientSessionReport();
        s.setId(1L);
        s.setClientId("client-001");
        s.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        return s;
    }

    @Test
    void getDetail_命中会话缓存_不查DB() {
        ClientSessionReport cached = session();
        when(sessionCacheService.getSession(anyString(), any())).thenReturn(cached);
        assertThat(service.getDetail("client-001", cached.getLoginTime())).isSameAs(cached);
    }

    @Test
    void getDetail_缓存未命中_回查DB() {
        when(sessionCacheService.getSession(anyString(), any())).thenReturn(null);
        when(sessionService.findByClientLogin(anyString(), any())).thenReturn(session());
        assertThat(service.getDetail("client-001", session().getLoginTime())).isNotNull();
    }

    @Test
    void getDetail_会话不存在_抛40401() {
        when(sessionCacheService.getSession(anyString(), any())).thenReturn(null);
        when(sessionService.findByClientLogin(anyString(), any())).thenReturn(null);
        assertThatThrownBy(() -> service.getDetail("client-001", LocalDateTime.now()))
                .isInstanceOf(SessionNotFoundException.class);
    }

    @Test
    void getTimeline_内存分页且带截断标记() {
        when(sessionService.findByClientLogin(anyString(), any())).thenReturn(session());
        List<ClientSessionReportLog> all = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            ClientSessionReportLog log = new ClientSessionReportLog();
            log.setId((long) i);
            all.add(log);
        }
        when(properties.getTimelineMaxRows()).thenReturn(30);
        when(logMapper.selectTimeline(anyString(), any(), anyInt())).thenReturn(all);

        // 全部 30 条达到上限 → truncated=true
        TimelineResult result = service.getTimeline("client-001", session().getLoginTime(), 1, 20);
        assertThat(result.getList()).hasSize(20);
        assertThat(result.getTotal()).isEqualTo(30);
        assertThat(result.isTruncated()).isTrue();
    }

    @Test
    void getTimeline_会话不存在_抛40401() {
        when(sessionService.findByClientLogin(anyString(), any())).thenReturn(null);
        assertThatThrownBy(() -> service.getTimeline("client-001", LocalDateTime.now(), 1, 20))
                .isInstanceOf(SessionNotFoundException.class);
    }
}
