package com.dsh.manager.service.system;

import com.dsh.manager.config.DependencyMonitorProperties;
import com.dsh.manager.domain.vo.SystemStatusVO;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * 依赖节点探测：配置解析、JDBC 连接串拼接、探测失败时的状态口径。
 *
 * <p>网络类断言只用「必然拒绝连接」的本地端口，避免依赖外部环境导致 CI 抖动。
 */
class DependencyProbeServiceTest {

    private DependencyProbeService service(List<String> dbNodes, List<String> redisNodes, DataSource ds) {
        DependencyMonitorProperties props = new DependencyMonitorProperties();
        props.setDbNodes(dbNodes);
        props.setRedisNodes(redisNodes);
        props.setTimeoutMs(300);
        return new DependencyProbeService(props, ds);
    }

    @Test
    void parsesNodeSpecWithOptionalLabel() {
        DependencyProbeService.NodeSpec plain = DependencyProbeService.NodeSpec.parse("10.0.0.11:3306");
        assertNotNull(plain);
        assertEquals("10.0.0.11", plain.host);
        assertEquals(3306, plain.port);
        assertEquals("", plain.label);

        DependencyProbeService.NodeSpec labeled = DependencyProbeService.NodeSpec.parse("10.0.0.12:3306#只读副本");
        assertNotNull(labeled);
        assertEquals("只读副本", labeled.label);
        assertTrue(labeled.display().contains("只读副本"));
    }

    @Test
    void rejectsMalformedNodeSpec() {
        assertNull(DependencyProbeService.NodeSpec.parse("10.0.0.11"));
        assertNull(DependencyProbeService.NodeSpec.parse(":3306"));
        assertNull(DependencyProbeService.NodeSpec.parse("10.0.0.11:abc"));
        assertNull(DependencyProbeService.NodeSpec.parse("10.0.0.11:70000"));
    }

    @Test
    void buildsJdbcUrlKeepingPrefixAndDatabase() {
        String url = DependencyProbeService.buildJdbcUrl(
                "jdbc:mysql://db-primary:3306/dsh_manager?useSSL=false", 
                DependencyProbeService.NodeSpec.parse("10.0.0.12:3306#replica"));
        assertTrue(url.startsWith("jdbc:mysql://10.0.0.12:3306/dsh_manager?"), url);
        assertTrue(url.contains("connectTimeout=2000"));
    }

    @Test
    void emptyListsProduceNoChecks() {
        assertTrue(service(List.of(), List.of(), mock(DataSource.class)).probeDatabaseNodes().isEmpty());
        assertTrue(service(List.of(), List.of(), mock(DataSource.class)).probeRedisNodes().isEmpty());
    }

    @Test
    void unreachableRedisNodeIsDown() {
        List<SystemStatusVO.Check> checks = service(List.of(), List.of("127.0.0.1:1#dead"), mock(DataSource.class))
                .probeRedisNodes();
        assertEquals(1, checks.size());
        assertEquals("DOWN", checks.get(0).getStatus());
        assertTrue(checks.get(0).getName().contains("dead"), "检查项要带上备注，便于定位是哪台节点");
    }

    @Test
    void databaseNodeWithoutCredentialsOnlyChecksPort() {
        // 非 Hikari 数据源拿不到账号密码：不可连通的节点直接判 DOWN，可连通的只会标 WARN（仅验端口）
        List<SystemStatusVO.Check> checks = service(List.of("127.0.0.1:1#db"), List.of(), mock(DataSource.class))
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
        List<SystemStatusVO.Check> checks = service(List.of("127.0.0.1:1"), List.of(), ds).probeDatabaseNodes();
        assertEquals(1, checks.size());
        assertTrue(List.of("OK", "DOWN", "WARN").contains(checks.get(0).getStatus()));
    }
}
