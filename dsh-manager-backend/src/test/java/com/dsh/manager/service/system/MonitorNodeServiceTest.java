package com.dsh.manager.service.system;

import com.dsh.manager.domain.dto.MonitorNodeRequest;
import com.dsh.manager.domain.entity.MonitorNode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.MonitorNodeMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 依赖节点清单：参数校验、唯一键冲突口径、写后缓存失效。 */
class MonitorNodeServiceTest {

    private MonitorNodeRequest req(String type, String host, Integer port) {
        MonitorNodeRequest r = new MonitorNodeRequest();
        r.setNodeType(type);
        r.setHost(host);
        r.setPort(port);
        return r;
    }

    @Test
    void createFillsDefaultsAndTrimsHost() {
        MonitorNodeMapper mapper = mock(MonitorNodeMapper.class);
        when(mapper.insert(any(MonitorNode.class))).thenReturn(1);
        MonitorNodeVOAssert.created(new MonitorNodeService(mapper).create(req("mysql", " 10.0.0.11 ", 3306)));
    }

    @Test
    void rejectsUnknownType() {
        MonitorNodeService service = new MonitorNodeService(mock(MonitorNodeMapper.class));
        assertThrows(ParamValidateException.class, () -> service.create(req("ORACLE", "10.0.0.1", 1521)));
    }

    @Test
    void rejectsIllegalPort() {
        MonitorNodeService service = new MonitorNodeService(mock(MonitorNodeMapper.class));
        assertThrows(ParamValidateException.class, () -> service.create(req("MYSQL", "10.0.0.1", 0)));
        assertThrows(ParamValidateException.class, () -> service.create(req("MYSQL", "10.0.0.1", 70000)));
        assertThrows(ParamValidateException.class, () -> service.create(req("MYSQL", "10.0.0.1", null)));
    }

    @Test
    void rejectsHostCarryingPortOrSlash() {
        MonitorNodeService service = new MonitorNodeService(mock(MonitorNodeMapper.class));
        assertThrows(ParamValidateException.class, () -> service.create(req("MYSQL", "10.0.0.1:3306", 3306)));
        assertThrows(ParamValidateException.class, () -> service.create(req("MYSQL", "", 3306)));
    }

    @Test
    void duplicateNodeIsRejectedWithReadableMessage() {
        MonitorNodeMapper mapper = mock(MonitorNodeMapper.class);
        when(mapper.insert(any(MonitorNode.class))).thenThrow(new DuplicateKeyException("uk_node"));
        ParamValidateException e = assertThrows(ParamValidateException.class,
                () -> new MonitorNodeService(mapper).create(req("REDIS", "10.0.0.21", 6379)));
        assertTrue(e.getMessage().contains("已存在"));
    }

    @Test
    void writeInvalidatesCacheSoNodeTakesEffectImmediately() {
        MonitorNodeMapper mapper = mock(MonitorNodeMapper.class);
        MonitorNode node = new MonitorNode();
        node.setNodeType("REDIS");
        node.setHost("10.0.0.21");
        node.setPort(6379);
        node.setEnabled(1);
        when(mapper.selectEnabledOrdered()).thenReturn(List.of(), List.of(node));
        when(mapper.insert(any(MonitorNode.class))).thenReturn(1);

        MonitorNodeService service = new MonitorNodeService(mapper);
        assertTrue(service.listEnabled().isEmpty());
        service.create(req("REDIS", "10.0.0.21", 6379));
        // 写后清缓存：下一次读必须重新查库，看到刚加的节点（等于无需重启即生效）
        assertEquals(1, service.listEnabled().size());
    }

    @Test
    void readFailureKeepsLastSnapshotInsteadOfThrowing() {
        MonitorNodeMapper mapper = mock(MonitorNodeMapper.class);
        when(mapper.selectEnabledOrdered()).thenThrow(new IllegalStateException("db down"));
        // 读清单失败不能让状态页 500：沿用空清单，由「数据库（本实例入口）」那项反映真实故障
        assertDoesNotThrow(() -> new MonitorNodeService(mapper).listEnabled());
    }

    /** 只关心新建结果里的关键字段，避免把断言写成整对象比对。 */
    private static final class MonitorNodeVOAssert {
        static void created(com.dsh.manager.domain.vo.MonitorNodeVO vo) {
            assertNotNull(vo);
            assertEquals("MYSQL", vo.getNodeType());
            assertEquals("10.0.0.11", vo.getHost());
            assertEquals(3306, vo.getPort());
            assertEquals(1, vo.getEnabled());
            assertEquals("10.0.0.11:3306", vo.getAddress());
        }
    }
}
