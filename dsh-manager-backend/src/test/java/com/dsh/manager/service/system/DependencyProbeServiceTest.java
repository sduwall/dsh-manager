package com.dsh.manager.service.system;

import com.dsh.manager.domain.entity.MonitorNode;
import com.dsh.manager.domain.vo.SystemStatusVO;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 依赖节点探测：JDBC 连接串拼接、按类型分流、探测失败时的状态口径。
 *
 * <p>清单已从配置挪到库里，这里用 mock 的 {@link MonitorNodeService} 提供节点；
 * 网络类断言只用「必然拒绝连接」的本地端口，避免依赖外部环境导致 CI 抖动。
 */
class DependencyProbeServiceTest {

    private MonitorNode node(String type, String host, int port, String label) {
        MonitorNode n = new MonitorNode();
        n.setNodeType(type);
        n.setHost(host);
        n.setPort(port);
        n.setLabel(label);
        n.setEnabled(1);
        return n;
    }

    private DependencyProbeService service(List<MonitorNode> nodes, DataSource ds) {
        MonitorNodeService nodeService = mock(MonitorNodeService.class);
        when(nodeService.listEnabled()).thenReturn(nodes);
        return new DependencyProbeService(nodeService, ds);
    }

    @Test
    void buildsJdbcUrlKeepingPrefixAndDatabase() {
        String url = DependencyProbeService.buildJdbcUrl(
                "jdbc:mysql://db-primary:3306/dsh_manager?useSSL=false", "10.0.0.12", 3307);
        assertTrue(url.startsWith("jdbc:mysql://10.0.0.12:3307/dsh_manager?"), url);
        assertTrue(url.contains("connectTimeout=2000"));
    }

    @Test
    void emptyListProducesNoChecks() {
        assertTrue(service(List.of(), mock(DataSource.class)).probeDatabaseNodes().isEmpty());
        assertTrue(service(List.of(), mock(DataSource.class)).probeRedisNodes().isEmpty());
    }

    @Test
    void nodesAreSplitByType() {
        List<MonitorNode> nodes = List.of(
                node("MYSQL", "127.0.0.1", 1, "db"),
                node("REDIS", "127.0.0.1", 1, "cache"));
        DataSource ds = mock(DataSource.class);
        assertEquals(1, service(nodes, ds).probeDatabaseNodes().size());
        assertEquals(1, service(nodes, ds).probeRedisNodes().size());
    }

    @Test
    void unreachableRedisNodeIsDown() {
        List<SystemStatusVO.Dependency> checks = service(
                List.of(node("REDIS", "127.0.0.1", 1, "dead")), mock(DataSource.class))
                .probeRedisNodes();
        assertEquals(1, checks.size());
        assertEquals("DOWN", checks.get(0).getStatus());
        assertTrue(checks.get(0).getName().contains("dead"), "检查项要带上备注，便于定位是哪台节点");
    }

    @Test
    void databaseNodeWithoutCredentialsOnlyChecksPort() {
        // 非 Hikari 数据源拿不到账号密码：不可连通的节点直接判 DOWN，可连通的只会标 WARN（仅验端口）
        List<SystemStatusVO.Dependency> checks = service(
                List.of(node("MYSQL", "127.0.0.1", 1, "db")), mock(DataSource.class))
                .probeDatabaseNodes();
        assertEquals(1, checks.size());
        assertEquals("DOWN", checks.get(0).getStatus());
        assertTrue(checks.get(0).getName().contains("db"));
    }

    @Test
    void databaseProbeNeverThrowsRegardlessOfDataSourceType() {
        // 换一种数据源实现也不能让状态页抛异常（页面 500 就失去诊断意义）
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setUrl("jdbc:mysql://127.0.0.1:1/dsh?useSSL=false");
        ds.setUsername("u");
        ds.setPassword("p");
        List<SystemStatusVO.Dependency> checks = service(List.of(node("MYSQL", "127.0.0.1", 1, "")), ds)
                .probeDatabaseNodes();
        assertEquals(1, checks.size());
        assertTrue(List.of("OK", "DOWN", "WARN").contains(checks.get(0).getStatus()));
    }
}

