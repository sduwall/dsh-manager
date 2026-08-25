package com.dsh.manager.service.cache;

import com.dsh.manager.config.ClientRedisProperties;
import com.dsh.manager.config.JacksonConfig;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 会话缓存 Redis 实现测试：key 拼接、TTL、JSON 往返、故障降级。
 *
 * <p>不依赖真实 Redis，{@link StringRedisTemplate} 由 Mockito 替身提供。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RedisSessionCacheServiceTest {

    private static final String CLIENT_ID = "AA-BB-CC-DD-EE-01";
    private static final LocalDateTime LOGIN_TIME = LocalDateTime.of(2026, 8, 20, 9, 0, 0);
    private static final String EXPECT_KEY = "dsh_client:session:AA-BB-CC-DD-EE-01:20260820090000";

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private ClientRedisProperties redisProperties;
    private ObjectMapper objectMapper;
    private RedisSessionCacheService service;

    @BeforeEach
    void setUp() {
        redisProperties = new ClientRedisProperties();
        redisProperties.setKeyPrefix("dsh_client:");
        redisProperties.setSessionCacheTtl(Duration.ofMinutes(30));
        // 与容器内 ObjectMapper 保持一致：注册全局宽松 LocalDateTime 模块
        objectMapper = new ObjectMapper().registerModule(new JacksonConfig().lenientLocalDateTimeModule());
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        service = new RedisSessionCacheService(redisTemplate, redisProperties, objectMapper);
    }

    @Test
    void putSession_按前缀拼接key并设置TTL() {
        service.putSession(newSession());

        verify(valueOperations).set(eq(EXPECT_KEY), anyString(), eq(Duration.ofMinutes(30)));
    }

    @Test
    void putSession_与getSession_时间字段往返不失真() throws Exception {
        ClientSessionReport session = newSession();
        String json = objectMapper.writeValueAsString(session);
        when(valueOperations.get(EXPECT_KEY)).thenReturn(json);

        ClientSessionReport actual = service.getSession(CLIENT_ID, LOGIN_TIME);

        assertThat(actual).isNotNull();
        assertThat(actual.getLoginTime()).isEqualTo(session.getLoginTime());
        assertThat(actual.getCloseTime()).isEqualTo(session.getCloseTime());
        assertThat(actual.getLastHeartbeatTime()).isEqualTo(session.getLastHeartbeatTime());
        assertThat(actual.getReportTime()).isEqualTo(session.getReportTime());
        assertThat(actual.getCreateTime()).isEqualTo(session.getCreateTime());
        assertThat(actual.getUpdateTime()).isEqualTo(session.getUpdateTime());
        assertThat(actual).isEqualTo(session);
    }

    @Test
    void getSession_未命中_返回null() {
        when(valueOperations.get(EXPECT_KEY)).thenReturn(null);

        assertThat(service.getSession(CLIENT_ID, LOGIN_TIME)).isNull();
    }

    @Test
    void getSession_Redis异常_降级返回null() {
        when(valueOperations.get(EXPECT_KEY)).thenThrow(new RuntimeException("connection refused"));

        assertThat(service.getSession(CLIENT_ID, LOGIN_TIME)).isNull();
    }

    @Test
    void getSession_JSON损坏_降级返回null() {
        when(valueOperations.get(EXPECT_KEY)).thenReturn("{not-json");

        assertThat(service.getSession(CLIENT_ID, LOGIN_TIME)).isNull();
    }

    @Test
    void evictSession_删除对应key() {
        service.evictSession(CLIENT_ID, LOGIN_TIME);

        verify(redisTemplate).delete(EXPECT_KEY);
    }

    @Test
    void evictSession_Redis异常_不抛出() {
        doThrow(new RuntimeException("down")).when(redisTemplate).delete(EXPECT_KEY);

        service.evictSession(CLIENT_ID, LOGIN_TIME);
    }

    @Test
    void putSession_Redis异常_不抛出() {
        doThrow(new RuntimeException("down")).when(valueOperations)
                .set(anyString(), anyString(), any(Duration.class));

        service.putSession(newSession());
    }

    private static ClientSessionReport newSession() {
        ClientSessionReport session = new ClientSessionReport();
        session.setId(1L);
        session.setClientId(CLIENT_ID);
        session.setApiKey("ak-test-001");
        session.setUserId("u-001");
        session.setUserName("张三");
        session.setDepartment("研发部");
        session.setTenantId("t-001");
        session.setUserIp("10.0.0.1");
        session.setClientVersion("1.2.3");
        session.setLoginTime(LOGIN_TIME);
        session.setCloseTime(LocalDateTime.of(2026, 8, 20, 10, 30, 15));
        session.setOnlineDuration(5415L);
        session.setStatus("ONLINE");
        session.setLastHeartbeatTime(LocalDateTime.of(2026, 8, 20, 10, 25, 0));
        session.setReportTime(LocalDateTime.of(2026, 8, 20, 10, 25, 1));
        session.setCreateTime(LocalDateTime.of(2026, 8, 20, 9, 0, 1));
        session.setUpdateTime(LocalDateTime.of(2026, 8, 20, 10, 25, 2));
        return session;
    }
}
