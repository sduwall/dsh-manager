package com.dsh.manager.service.system;

import com.dsh.manager.domain.entity.InstanceStatus;
import com.dsh.manager.domain.vo.DependencyVO;
import com.dsh.manager.domain.vo.InstanceOverviewVO;
import com.dsh.manager.domain.vo.InstanceStatusVO;
import com.dsh.manager.domain.vo.SystemStatusVO;
import com.dsh.manager.repository.InstanceStatusMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.env.MockEnvironment;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 多实例注册与聚合：心跳写入、离线判定、聚合结论、明细回退。
 *
 * <p>这些断言覆盖的是「页面会不会把一台机器的状态说成整个平台」这个具体风险，
 * 所以既有纯函数（worstStatus）也有整条 overview 链路。
 */
class InstanceRegistryServiceTest {

    private InstanceStatusMapper mapper;
    private SystemStatusService statusService;
    private InstanceRegistryService service;

    @BeforeEach
    void setUp() {
        mapper = mock(InstanceStatusMapper.class);
        statusService = mock(SystemStatusService.class);
        MockEnvironment env = new MockEnvironment();
        env.setProperty("server.port", "18080");
        // 生产环境由 Spring Boot 注入带 JavaTimeModule 的 ObjectMapper；测试里显式注册同款模块，
        // 否则 LocalDateTime 字段会序列化失败——心跳会静默 catch 掉，测试就变成假绿。
        service = new InstanceRegistryService(mapper, statusService, newMapper(), env);
        when(statusService.snapshot()).thenReturn(snapshotWith("OK", "数据库", "连接正常"));
    }

    private static ObjectMapper newMapper() {
        return new ObjectMapper().findAndRegisterModules();
    }

    private SystemStatusVO snapshotWith(String status, String name, String detail) {
        SystemStatusVO vo = new SystemStatusVO();
        vo.setGeneratedAt(LocalDateTime.now());
        vo.setHeapUsedMb(128);
        vo.setHeapMaxMb(512);
        vo.setDiskFreeMb(1024);
        vo.setDiskTotalMb(4096);
        vo.setDbLatencyMs(3);
        vo.setChecks(new java.util.ArrayList<>(List.of(new SystemStatusVO.Check(name, status, detail, 3L))));
        return vo;
    }

    @Test
    void heartbeatWritesIdentityAndSnapshot() throws Exception {
        service.heartbeat();

        ArgumentCaptor<InstanceStatus> captor = ArgumentCaptor.forClass(InstanceStatus.class);
        verify(mapper).upsert(captor.capture());
        InstanceStatus row = captor.getValue();
        assertTrue(row.getInstanceId().endsWith(":18080"), "实例标识应带真实端口");
        assertEquals(18080, row.getPort());
        assertEquals("dsh-manager-backend", row.getServiceName(), "服务名缺省取后端服务名，页面按它分组");
        assertNotNull(row.getHeartbeatTime());
        assertNotNull(row.getSnapshotJson());
        // 快照要能被还原，管控端展开明细靠它
        SystemStatusVO restored = newMapper().readValue(row.getSnapshotJson(), SystemStatusVO.class);
        assertEquals(128, restored.getHeapUsedMb());
        assertEquals("数据库", restored.getChecks().get(0).getName());
    }

    @Test
    void overviewAggregatesOnlineOfflineAndWorst() {
        InstanceStatus online = row("host-a:8080", "1.0.0", LocalDateTime.now().minusSeconds(5),
                snapshotWith("OK", "数据库", "连接正常"));
        InstanceStatus warn = row("host-b:8080", "1.0.0", LocalDateTime.now().minusSeconds(10),
                snapshotWith("WARN", "磁盘", "剩余 3%"));
        InstanceStatus offline = row("host-c:8080", "0.9.0", LocalDateTime.now().minusMinutes(10),
                snapshotWith("OK", "数据库", "连接正常"));
        when(mapper.selectAllOrderByHeartbeat()).thenReturn(List.of(online, warn, offline));

        InstanceOverviewVO overview = service.overview();

        assertEquals(3, overview.getTotal());
        assertEquals(2, overview.getOnline());
        assertEquals(1, overview.getOffline());
        assertEquals("WARN", overview.getWorstStatus());
        assertEquals(Map.of("1.0.0", 2, "0.9.0", 1), overview.getVersions());
        InstanceStatusVO offlineRow = overview.getInstances().stream()
                .filter(v -> v.getInstanceId().equals("host-c:8080")).findFirst().orElseThrow();
        assertEquals("OFFLINE", offlineRow.getStatus(), "超时未心跳的实例不能算健康");
        assertFalse(offlineRow.isOnline());
    }

    @Test
    void offlineInstanceDegradesOverallStatus() {
        // 幸存实例都健康，但少了一台也是降级，不能报「正常」
        when(mapper.selectAllOrderByHeartbeat()).thenReturn(List.of(
                row("host-a:8080", "1.0.0", LocalDateTime.now().minusSeconds(5), snapshotWith("OK", "数据库", "连接正常")),
                row("host-b:8080", "1.0.0", LocalDateTime.now().minusMinutes(30), snapshotWith("OK", "数据库", "连接正常"))));
        assertEquals("WARN", service.overview().getWorstStatus());
    }

    @Test
    void allOfflineIsDown() {
        when(mapper.selectAllOrderByHeartbeat()).thenReturn(List.of(
                row("host-a:8080", "1.0.0", LocalDateTime.now().minusMinutes(30), snapshotWith("OK", "数据库", "连接正常"))));
        assertEquals("DOWN", service.overview().getWorstStatus());
    }

    @Test
    void overviewDegradesWhenRegistryUnreadable() {        when(mapper.selectAllOrderByHeartbeat()).thenThrow(new RuntimeException("db down"));

        InstanceOverviewVO overview = service.overview();

        // 读不到注册表时给可读结论，而不是让整个状态页 500
        assertEquals("UNKNOWN", overview.getWorstStatus());
        assertTrue(overview.getInstances().isEmpty());
    }

    @Test
    void detailFallsBackToLocalSnapshotForUnknownInstance() {
        when(mapper.selectAllOrderByHeartbeat()).thenReturn(List.of());

        SystemStatusVO detail = service.detail("ghost:9999");

        assertNotNull(detail);
        assertTrue(detail.getInstanceId().endsWith(":18080"));
    }

    @Test
    void worstStatusPrefersDownAndIgnoresSkip() {
        SystemStatusVO vo = snapshotWith("SKIP", "Redis", "未启用");
        vo.getChecks().add(new SystemStatusVO.Check("Centrifugo", "WARN", "未返回数据", null));
        assertEquals("WARN", InstanceRegistryService.worstStatus(vo));

        vo.getChecks().add(new SystemStatusVO.Check("数据库", "DOWN", "连接超时", null));
        assertEquals("DOWN", InstanceRegistryService.worstStatus(vo));
        assertEquals("数据库", InstanceRegistryService.worstCheck(vo).getName());
    }

    @Test
    void dependenciesMergeAcrossInstancesTakingWorst() {
        // 同一个 MySQL 节点被两台实例各测一次：页面只应出现一行，状态取最差，并标出几台可达
        SystemStatusVO a = snapshotWith("OK", "数据库", "连接正常");
        a.getDependencies().add(new SystemStatusVO.Dependency(
                "MYSQL", "MySQL 节点 10.0.0.12:3306", "10.0.0.12:3306", "OK", "SELECT 1 正常", 3L));
        SystemStatusVO b = snapshotWith("OK", "数据库", "连接正常");
        b.getDependencies().add(new SystemStatusVO.Dependency(
                "MYSQL", "MySQL 节点 10.0.0.12:3306", "10.0.0.12:3306", "DOWN", "Connection refused", 2000L));
        b.getDependencies().add(new SystemStatusVO.Dependency(
                "OIDC", "OIDC 认证服务", "http://idp:9000", "OK", "discovery 正常", 5L));
        when(mapper.selectAllOrderByHeartbeat()).thenReturn(List.of(
                row("host-a:8080", "1.0.0", LocalDateTime.now().minusSeconds(5), a),
                row("host-b:8080", "1.0.0", LocalDateTime.now().minusSeconds(5), b)));

        List<DependencyVO> deps = service.overview().getDependencies();

        assertEquals(2, deps.size());
        DependencyVO mysql = deps.get(0);
        assertEquals("MYSQL", mysql.getKind(), "数据存储排在实时通道/认证服务前面");
        assertEquals("DOWN", mysql.getStatus(), "一台实例连不上就是 DOWN，不能因为另一台正常而报 OK");
        assertEquals(2, mysql.getInstances());
        assertEquals(1, mysql.getOkInstances());
        assertEquals(1, mysql.getDownInstances());
        assertEquals("Connection refused", mysql.getDetail());
        assertEquals(2, mysql.getProbes().size(), "点开节点要能看到各实例各自的探测结果");
        assertEquals("host-b:8080", mysql.getProbes().get(1).getInstanceId());
        assertEquals("OIDC", deps.get(1).getKind());
    }

    private InstanceStatus row(String id, String version, LocalDateTime heartbeat, SystemStatusVO snapshot) {
        InstanceStatus row = new InstanceStatus();
        row.setInstanceId(id);
        row.setHostname(id.split(":")[0]);
        row.setPort(Integer.parseInt(id.split(":")[1]));
        row.setVersion(version);
        row.setStartTime(LocalDateTime.now().minusHours(2));
        row.setHeartbeatTime(heartbeat);
        try {
            row.setSnapshotJson(newMapper().writeValueAsString(snapshot));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return row;
    }
}

