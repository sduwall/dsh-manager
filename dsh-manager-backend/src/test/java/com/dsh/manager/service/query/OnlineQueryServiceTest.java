package com.dsh.manager.service.query;

import com.dsh.manager.config.ClientRedisProperties;
import com.dsh.manager.domain.dto.OnlineQueryCondition;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.vo.OnlineSummaryVO;
import com.dsh.manager.repository.ClientSessionReportMapper;
import com.dsh.manager.service.cache.OnlineZSetService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 在线监控查询测试：分页/筛选、Redis ZCARD 加速与 DB 回退。
 */
@ExtendWith(MockitoExtension.class)
class OnlineQueryServiceTest {

    @Mock
    private ClientSessionReportMapper mapper;
    @Mock
    private OnlineZSetService onlineZSetService;
    @Mock
    private ClientRedisProperties redisProperties;

    private OnlineQueryService service;

    @BeforeEach
    void setUp() {
        service = new OnlineQueryService(mapper, onlineZSetService, redisProperties);
    }

    @Test
    void listOnline_分页返回total() {
        OnlineQueryCondition cond = new OnlineQueryCondition();
        cond.setSize(20);
        when(mapper.selectOnlinePage(any(), anyInt(), anyInt())).thenReturn(List.of(new ClientSessionReport()));
        when(mapper.countOnline(any())).thenReturn(5L);

        PageResult<ClientSessionReport> result = service.listOnline(cond);

        assertThat(result.getList()).hasSize(1);
        assertThat(result.getTotal()).isEqualTo(5L);
        assertThat(result.getPage()).isEqualTo(1);
    }

    @Test
    void listOnline_size超上限_抛40001() {
        OnlineQueryCondition cond = new OnlineQueryCondition();
        cond.setSize(101);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.listOnline(cond))
                .isInstanceOf(com.dsh.manager.exception.ParamValidateException.class);
    }

    @Test
    void summary_Redis关闭_走DB总数() {
        when(redisProperties.isEnabled()).thenReturn(false);
        when(mapper.countOnlineTotal()).thenReturn(10L);
        when(mapper.groupOnlineBy(anyString())).thenReturn(List.of(new OnlineSummaryVO.KeyCount("t-1", 10)));

        OnlineSummaryVO vo = service.summary();
        assertThat(vo.getOnlineTotal()).isEqualTo(10L);
        assertThat(vo.getByTenant()).hasSize(1);
    }

    @Test
    void summary_Redis启用_ZCARD可用_用ZSet() {
        when(redisProperties.isEnabled()).thenReturn(true);
        when(onlineZSetService.countOnline()).thenReturn(88L);
        when(mapper.groupOnlineBy(anyString())).thenReturn(List.of());

        OnlineSummaryVO vo = service.summary();
        assertThat(vo.getOnlineTotal()).isEqualTo(88L);
        verify(mapper).groupOnlineBy("tenant_id");
        verify(mapper).groupOnlineBy("department");
        verify(mapper).groupOnlineBy("client_version");
    }

    @Test
    void summary_Redis启用但故障_ZCARD返回负_回退DB() {
        when(redisProperties.isEnabled()).thenReturn(true);
        when(onlineZSetService.countOnline()).thenReturn(-1L);
        when(mapper.countOnlineTotal()).thenReturn(10L);
        when(mapper.groupOnlineBy(anyString())).thenReturn(List.of());

        OnlineSummaryVO vo = service.summary();
        assertThat(vo.getOnlineTotal()).isEqualTo(10L);
    }
}
