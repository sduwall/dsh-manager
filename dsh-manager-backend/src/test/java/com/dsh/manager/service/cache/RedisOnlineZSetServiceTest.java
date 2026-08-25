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
import org.springframework.data.redis.core.ZSetOperations;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 在线 ZSet Redis 实现测试：key/member/score 语义与故障降级。
 *
 * <p>不依赖真实 Redis，{@link StringRedisTemplate} 由 Mockito 替身提供。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RedisOnlineZSetServiceTest {

    private static final String CLIENT_ID = "AA-BB-CC-DD-EE-01";
    private static final LocalDateTime LOGIN_TIME = LocalDateTime.of(2026, 8, 20, 9, 0, 0);
    private static final String EXPECT_KEY = "dsh_client:online:sessions";
    private static final String EXPECT_MEMBER = "AA-BB-CC-DD-EE-01#20260820090000";

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ZSetOperations<String, String> zSetOperations;

    private RedisOnlineZSetService service;

    @BeforeEach
    void setUp() {
        ClientRedisProperties redisProperties = new ClientRedisProperties();
        redisProperties.setKeyPrefix("dsh_client:");
        when(redisTemplate.opsForZSet()).thenReturn(zSetOperations);
        service = new RedisOnlineZSetService(redisTemplate, redisProperties);
    }

    @Test
    void addOnline_score为心跳时间的东八区毫秒() {
        LocalDateTime lastHeartbeat = LocalDateTime.of(2026, 8, 20, 9, 5, 0);
        double expectScore = lastHeartbeat.atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();

        service.addOnline(CLIENT_ID, LOGIN_TIME, lastHeartbeat);

        verify(zSetOperations).add(EXPECT_KEY, EXPECT_MEMBER, expectScore);
    }

    @Test
    void addOnline_心跳时间为null_score为0() {
        service.addOnline(CLIENT_ID, LOGIN_TIME, null);

        verify(zSetOperations).add(EXPECT_KEY, EXPECT_MEMBER, 0d);
    }

    @Test
    void addOnline_Redis异常_不抛出() {
        when(zSetOperations.add(anyString(), anyString(), anyDouble()))
                .thenThrow(new RuntimeException("down"));

        service.addOnline(CLIENT_ID, LOGIN_TIME, LOGIN_TIME);
    }

    @Test
    void removeOnline_移除对应member() {
        service.removeOnline(CLIENT_ID, LOGIN_TIME);

        verify(zSetOperations).remove(EXPECT_KEY, EXPECT_MEMBER);
    }

    @Test
    void rangeByScore_返回成员集合() {
        when(zSetOperations.rangeByScore(EXPECT_KEY, 0, 100L)).thenReturn(Set.of(EXPECT_MEMBER));

        assertThat(service.rangeByScore(100L)).containsExactly(EXPECT_MEMBER);
    }

    @Test
    void rangeByScore_结果为null_返回空集() {
        when(zSetOperations.rangeByScore(EXPECT_KEY, 0, 100L)).thenReturn(null);

        assertThat(service.rangeByScore(100L)).isEmpty();
    }

    @Test
    void rangeByScore_Redis异常_降级返回空集() {
        when(zSetOperations.rangeByScore(anyString(), anyDouble(), anyDouble()))
                .thenThrow(new RuntimeException("down"));

        assertThat(service.rangeByScore(100L)).isEmpty();
    }

    @Test
    void countOnline_返回ZCARD结果() {
        when(zSetOperations.size(EXPECT_KEY)).thenReturn(7L);

        assertThat(service.countOnline()).isEqualTo(7L);
    }

    @Test
    void countOnline_结果为null_返回负一哨兵() {
        when(zSetOperations.size(EXPECT_KEY)).thenReturn(null);

        assertThat(service.countOnline()).isEqualTo(-1L);
    }

    @Test
    void countOnline_Redis异常_返回负一哨兵() {
        when(zSetOperations.size(anyString())).thenThrow(new RuntimeException("down"));

        assertThat(service.countOnline()).isEqualTo(-1L);
    }

    @Test
    void buildMember与parseMember往返一致() {
        String member = RedisOnlineZSetService.buildMember(CLIENT_ID, LOGIN_TIME);
        assertThat(member).isEqualTo(EXPECT_MEMBER);

        String[] parts = RedisOnlineZSetService.parseMember(member);
        assertThat(parts[0]).isEqualTo(CLIENT_ID);
        assertThat(parts[1]).isEqualTo("20260820090000");
    }

    @Test
    void parseMember_无分隔符_登录时间为null() {
        String[] parts = RedisOnlineZSetService.parseMember("only-client-id");

        assertThat(parts[0]).isEqualTo("only-client-id");
        assertThat(parts[1]).isNull();
    }
}
