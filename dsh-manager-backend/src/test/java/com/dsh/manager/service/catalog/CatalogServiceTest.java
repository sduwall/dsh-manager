package com.dsh.manager.service.catalog;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.ClientAccessContext;
import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.service.plugin.CatalogStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class CatalogServiceTest {

    private CatalogStore catalogStore;
    private CatalogService service;

    @BeforeEach
    void setUp() {
        catalogStore = mock(CatalogStore.class);
        service = new CatalogService(catalogStore);
    }

    @Test
    void detailAlwaysRequiresOnlineStatus() {
        when(catalogStore.selectOne(anyString(), any(QueryWrapper.class))).thenAnswer(invocation -> {
            QueryWrapper<CatalogEntity> qw = invocation.getArgument(1);
            String sql = qw.getSqlSegment();
            assertTrue(sql.contains("status ="), "客户端详情查询必须过滤下架项: " + sql);
            return null;
        });

        assertNull(service.detail(7L, null));
        assertNull(service.detail(null, "dsh-demo"));

        // 未传 type 时：插件表优先 + 技能表兜底，每个入参各查两次。
        verify(catalogStore, times(4)).selectOne(anyString(), any(QueryWrapper.class));
    }

    @Test
    void detailWithExplicitTypeDoesNotFallback() {
        when(catalogStore.selectOne(anyString(), any(QueryWrapper.class))).thenReturn(null);

        assertNull(service.detail("SKILL", 7L, null));

        verify(catalogStore, times(1)).selectOne(eq("SKILL"), any(QueryWrapper.class));
    }

    private CatalogEntity catalog(String code, String rule) {
        CatalogEntity e = new CatalogEntity();
        e.setId(1L);
        e.setCapCode(code);
        e.setCapType("PLUGIN");
        e.setName(code);
        e.setVersion("1.0.0");
        e.setStatus(1);
        e.setAccessRule(rule);
        return e;
    }

    @Test
    void listFiltersByAccessRule() {
        String rule = "{\"logic\":\"AND\",\"conditions\":[{\"type\":\"USER\",\"values\":[\"alice\"]}]}";
        when(catalogStore.selectList(eq("PLUGIN"), any(QueryWrapper.class)))
                .thenReturn(List.of(catalog("open", ""), catalog("gated", rule)));

        ClientAccessContext alice = ClientAccessContext.builder().user("alice").build();
        List<?> allowed = service.list("PLUGIN", null, null, alice);
        assertEquals(2, allowed.size(), "未配条件的条目 + 命中 USER 的条目都可见");

        ClientAccessContext bob = ClientAccessContext.builder().user("bob").build();
        List<?> restricted = service.list("PLUGIN", null, null, bob);
        assertEquals(1, restricted.size(), "USER 不匹配的条目被过滤");
    }

    @Test
    void detailReturnsNullWhenAccessRuleNotSatisfied() {
        String rule = "{\"logic\":\"AND\",\"conditions\":[{\"type\":\"IP\",\"values\":[\"10.0.0.5\"]}]}";
        when(catalogStore.selectOne(eq("PLUGIN"), any(QueryWrapper.class)))
                .thenReturn(catalog("gated", rule));

        ClientAccessContext wrongIp = ClientAccessContext.builder().ip("1.2.3.4").build();
        assertNull(service.detail("PLUGIN", null, "gated", wrongIp), "IP 不匹配按未找到处理");

        ClientAccessContext rightIp = ClientAccessContext.builder().ip("10.0.0.5").build();
        assertNotNull(service.detail("PLUGIN", null, "gated", rightIp));
    }

    @Test
    void managementListDoesNotFilter() {
        String rule = "{\"logic\":\"AND\",\"conditions\":[{\"type\":\"USER\",\"values\":[\"alice\"]}]}";
        when(catalogStore.selectList(eq("PLUGIN"), any(QueryWrapper.class)))
                .thenReturn(List.of(catalog("gated", rule)));

        // ctx=null（管理端）不过滤，仍返回全部
        assertEquals(1, service.list("PLUGIN", null, null, null).size());
    }
}
