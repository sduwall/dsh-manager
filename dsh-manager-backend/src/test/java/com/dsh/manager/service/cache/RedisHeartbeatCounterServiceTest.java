package com.dsh.manager.service.cache;

import com.dsh.manager.config.ClientRedisProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 心跳序号计数 Redis 实现测试：key 格式、首次 TTL、故障降级。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RedisHeartbeatCounterServiceTest {

    private static final String CLIENT_ID = "AA-BB-CC-DD-EE-01";
    private static final LocalDateTime LOGIN_TIME = LocalDateTime.of(2026, 8, 20, 9, 0, 0);
    private static final String EXPECT_KEY = "dsh_client:hb:AA-BB-CC-DD-EE-01:20260820090000";

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private RedisHeartbeatCounterService service;

    @BeforeEach
    void setUp() {
        ClientRedisProperties redisProperties = new ClientRedisProperties();
        redisProperties.setKeyPrefix("dsh_client:");
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        service = new RedisHeartbeatCounterService(redisTemplate, redisProperties);
    }

    @Test
    void increment_首次自增_设置24小时TTL() {
        when(valueOperations.increment(EXPECT_KEY)).thenReturn(1L);

        assertThat(service.increment(CLIENT_ID, LOGIN_TIME)).isEqualTo(1L);
        verify(redisTemplate).expire(EXPECT_KEY, Duration.ofHours(24));
    }

    @Test
    void increment_非首次自增_不再设置TTL() {
        when(valueOperations.increment(EXPECT_KEY)).thenReturn(5L);

        assertThat(service.increment(CLIENT_ID, LOGIN_TIME)).isEqualTo(5L);
        verify(redisTemplate, never()).expire(anyString(), any(Duration.class));
    }

    @Test
    void increment_结果为null_返回负一回退哈希采样() {
        when(valueOperations.increment(EXPECT_KEY)).thenReturn(null);

        assertThat(service.increment(CLIENT_ID, LOGIN_TIME)).isEqualTo(-1L);
    }

    @Test
    void increment_Redis异常_返回负一回退哈希采样() {
        when(valueOperations.increment(anyString())).thenThrow(new RuntimeException("down"));

        assertThat(service.increment(CLIENT_ID, LOGIN_TIME)).isEqualTo(-1L);
    }
}
