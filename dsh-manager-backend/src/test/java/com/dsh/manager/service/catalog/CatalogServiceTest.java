package com.dsh.manager.service.catalog;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.repository.CatalogMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CatalogServiceTest {

    private CatalogMapper catalogMapper;
    private CatalogService service;

    @BeforeEach
    void setUp() {
        catalogMapper = mock(CatalogMapper.class);
        service = new CatalogService(catalogMapper);
    }

    @Test
    void detailAlwaysRequiresOnlineStatus() {
        when(catalogMapper.selectOne(any(QueryWrapper.class))).thenAnswer(invocation -> {
            QueryWrapper<CatalogEntity> qw = invocation.getArgument(0);
            String sql = qw.getSqlSegment();
            assertTrue(sql.contains("status ="), "客户端详情查询必须过滤下架项: " + sql);
            return null;
        });

        assertNull(service.detail(7L, null));
        assertNull(service.detail(null, "dsh-demo"));

        verify(catalogMapper, times(2)).selectOne(any(QueryWrapper.class));
        verify(catalogMapper, never()).selectById(any());
    }
}
