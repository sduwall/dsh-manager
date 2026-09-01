package com.dsh.manager.service.ratelimit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * Redis 原子固定窗口计数器单元测试（验证 Lua 返回语义与降级）。
 */
@ExtendWith(MockitoExtension.class)
class RedisRateCounterTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    private RedisRateCounter counter;

    @BeforeEach
    void setUp() {
        counter = new RedisRateCounter(redisTemplate);
    }

    @Test
    void 脚本返回0_放行() {
        when(redisTemplate.execute(any(), anyList(), any(), any())).thenReturn(0L);
        assertThat(counter.tryAcquire("k", 60, 3)).isTrue();
    }

    @Test
    void 脚本返回超过limit_拦截() {
        when(redisTemplate.execute(any(), anyList(), any(), any())).thenReturn(4L);
        assertThat(counter.tryAcquire("k", 60, 3)).isFalse();
    }

    @Test
    void Redis异常_降级放行() {
        when(redisTemplate.execute(any(), anyList(), any(), any())).thenThrow(new RuntimeException("boom"));
        assertThat(counter.tryAcquire("k", 60, 3)).isTrue();
    }
}
