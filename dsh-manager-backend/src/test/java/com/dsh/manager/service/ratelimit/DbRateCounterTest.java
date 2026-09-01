package com.dsh.manager.service.ratelimit;

import com.dsh.manager.repository.ApiRateLimitCounterMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 数据库限流计数器单元测试（验证固定窗口原子自增语义与降级放行）。
 */
@ExtendWith(MockitoExtension.class)
class DbRateCounterTest {

    @Mock
    private ApiRateLimitCounterMapper mapper;

    private DbRateCounter counter;

    @BeforeEach
    void setUp() {
        counter = new DbRateCounter(mapper);
    }

    @Test
    void 窗口内计数达到上限_拦截() {
        // 第 1~3 次自增后返回 1/2/3，第 4 次返回 4
        when(mapper.selectCount(anyString(), anyLong()))
                .thenReturn(1).thenReturn(2).thenReturn(3).thenReturn(4);
        assertThat(counter.tryAcquire("k", 60, 3)).isTrue();
        assertThat(counter.tryAcquire("k", 60, 3)).isTrue();
        assertThat(counter.tryAcquire("k", 60, 3)).isTrue();
        assertThat(counter.tryAcquire("k", 60, 3)).isFalse();
        verify(mapper, times(4)).increment(anyString(), anyLong(), anyInt());
    }

    @Test
    void 不同键独立计数() {
        when(mapper.selectCount(anyString(), anyLong())).thenReturn(1);
        assertThat(counter.tryAcquire("a", 60, 1)).isTrue();
        assertThat(counter.tryAcquire("b", 60, 1)).isTrue();
        // a 再次命中：返回 2 → 超出上限 1 → 拦截
        when(mapper.selectCount(anyString(), anyLong())).thenReturn(2);
        assertThat(counter.tryAcquire("a", 60, 1)).isFalse();
    }

    @Test
    void DB异常_降级放行() {
        when(mapper.increment(anyString(), anyLong(), anyInt())).thenThrow(new RuntimeException("boom"));
        assertThat(counter.tryAcquire("k", 60, 3)).isTrue();
    }
}
