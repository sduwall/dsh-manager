package com.dsh.manager.scheduler;

import com.dsh.manager.config.ClientRedisProperties;
import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.service.cache.OnlineZSetService;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.log.ReportLogService;
import com.dsh.manager.service.session.OnlineDurationResolver;
import com.dsh.manager.service.session.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 超时检测调度器测试：Redis ZSet 路径与 DB 扫描路径。
 */
@ExtendWith(MockitoExtension.class)
class TimeoutDetectionSchedulerTest {

    @Mock
    private SessionService sessionService;
    @Mock
    private ReportLogService reportLogService;
    @Mock
    private OnlineZSetService onlineZSetService;
    @Mock
    private SessionCacheService sessionCacheService;
    @Mock
    private ClientReportProperties properties;
    @Mock
    private ClientRedisProperties redisProperties;

    private TimeoutDetectionScheduler scheduler;

    @BeforeEach
    void setUp() {
        // 默认配置：online-duration-source=SERVER
        scheduler = new TimeoutDetectionScheduler(sessionService, reportLogService,
                onlineZSetService, sessionCacheService, properties, redisProperties,
                new OnlineDurationResolver(new ClientReportProperties()));
        when(properties.getTimeoutThreshold()).thenReturn(Duration.ofMinutes(15));
    }

    @Test
    void detectTimeout_Redis关闭_扫描DB并标记() {
        when(redisProperties.isEnabled()).thenReturn(false);
        ClientSessionReport s = new ClientSessionReport();
        s.setId(1L);
        s.setClientId("client-001");
        s.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        s.setLastHeartbeatTime(LocalDateTime.of(2026, 8, 20, 9, 10, 0));
        when(sessionService.findTimeoutSessions(any())).thenReturn(List.of(s));

        scheduler.detectTimeout();

        verify(sessionService).markTimeout(s);
        // 服务端计算：09:00 → 09:10 = 600 秒
        verify(reportLogService).insertTimeoutLog("client-001", s.getLoginTime(), 1L,
                s.getLastHeartbeatTime(), 600L);
    }

    @Test
    void detectTimeout_Redis启用_ZSet超时成员标记并清理() {
        when(redisProperties.isEnabled()).thenReturn(true);
        // member=client-001#20260820090000，lastHeartbeat 已超时
        when(onlineZSetService.rangeByScore(anyLong())).thenReturn(Set.of("client-001#20260820090000"));
        ClientSessionReport s = new ClientSessionReport();
        s.setId(1L);
        s.setClientId("client-001");
        s.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        s.setStatus("ONLINE");
        s.setLastHeartbeatTime(LocalDateTime.of(2026, 8, 20, 8, 0, 0));
        s.setOnlineDuration(60L);
        when(sessionService.findByClientLogin("client-001", s.getLoginTime())).thenReturn(s);

        scheduler.detectTimeout();

        verify(sessionService).markTimeout(s);
        verify(sessionCacheService).evictSession("client-001", s.getLoginTime());
        verify(onlineZSetService).removeOnline("client-001", s.getLoginTime());
    }

    @Test
    void detectTimeout_Redis启用_成员心跳已刷新_跳过() {
        when(redisProperties.isEnabled()).thenReturn(true);
        when(onlineZSetService.rangeByScore(anyLong())).thenReturn(Set.of("client-001#20260820090000"));
        ClientSessionReport s = new ClientSessionReport();
        s.setId(1L);
        s.setClientId("client-001");
        s.setLoginTime(LocalDateTime.of(2026, 8, 20, 9, 0, 0));
        s.setStatus("ONLINE");
        // lastHeartbeat 晚于 threshold（当前时间）→ 跳过
        s.setLastHeartbeatTime(LocalDateTime.now().plusMinutes(5));
        when(sessionService.findByClientLogin(anyString(), any())).thenReturn(s);

        scheduler.detectTimeout();

        verify(sessionService, never()).markTimeout(s);
    }
}
