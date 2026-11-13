package com.dsh.manager.service.ratelimit;

import com.dsh.manager.config.RateLimitProperties;
import com.dsh.manager.domain.entity.ApiRateLimitRule;
import com.dsh.manager.repository.ApiRateLimitRuleMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 全局限流拦截器单元测试：匹配优先级、维度解析、放行/拦截。
 */
@ExtendWith(MockitoExtension.class)
class ApiRateLimitInterceptorTest {

    @Mock
    private ApiRateLimitRuleMapper mapper;

    private final RateLimitProperties props = new RateLimitProperties();
    private RateLimitRuleCache cache;
    private final RateCounter counter = org.mockito.Mockito.mock(RateCounter.class);
    private ApiRateLimitInterceptor interceptor;

    @BeforeEach
    void setUp() {
        cache = new RateLimitRuleCache(mapper, props);
        interceptor = new ApiRateLimitInterceptor(cache, counter, props, new com.fasterxml.jackson.databind.ObjectMapper());
    }

    private ApiRateLimitRule rule(Long id, String pattern, String scope, int limit, int window) {
        ApiRateLimitRule r = new ApiRateLimitRule();
        r.setId(id);
        r.setPathPattern(pattern);
        r.setScope(scope);
        r.setLimitCount(limit);
        r.setWindowSeconds(window);
        r.setEnabled(1);
        return r;
    }

    private void load(ApiRateLimitRule... rules) {
        when(mapper.selectList(any())).thenReturn(List.of(rules));
        cache.refresh();
    }

    @Test
    void 无规则_默认放行() throws Exception {
        load();
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/client/feedback/submit");
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(req, res, new Object())).isTrue();
    }

    @Test
    void 命中规则_计数放行() throws Exception {
        load(rule(1L, "/api/v1/client/feedback/submit", "IP", 3, 60));
        when(counter.tryAcquire(any(), anyInt(), anyInt())).thenReturn(true);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/client/feedback/submit");
        req.addHeader("X-Forwarded-For", "10.0.0.1");
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(req, res, new Object())).isTrue();
    }

    @Test
    void 命中规则_计数超额_返回429() throws Exception {
        load(rule(1L, "/api/v1/client/feedback/submit", "IP", 3, 60));
        when(counter.tryAcquire(any(), anyInt(), anyInt())).thenReturn(false);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/client/feedback/submit");
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(req, res, new Object())).isFalse();
        assertThat(res.getStatus()).isEqualTo(429);
    }

    @Test
    void 具体路径优先于通配() throws Exception {
        ApiRateLimitRule specific = rule(10L, "/api/v1/client/feedback/submit", "IP", 3, 60);
        ApiRateLimitRule wildcard = rule(11L, "/api/v1/client/**", "IP", 3, 60);
        load(specific, wildcard);
        when(counter.tryAcquire(any(), anyInt(), anyInt())).thenReturn(true);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/client/feedback/submit");
        MockHttpServletResponse res = new MockHttpServletResponse();
        interceptor.preHandle(req, res, new Object());
        ArgumentCaptor<String> keyCap = ArgumentCaptor.forClass(String.class);
        verify(counter).tryAcquire(keyCap.capture(), anyInt(), anyInt());
        assertThat(keyCap.getValue()).contains(":10:");
    }

    @Test
    void TOKEN维度_无用户上下文时按令牌摘要计数且不泄露token明文() throws Exception {
        load(rule(1L, "/api/v1/client/feedback/submit", "TOKEN", 3, 60));
        when(counter.tryAcquire(any(), anyInt(), anyInt())).thenReturn(true);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/client/feedback/submit");
        req.addHeader("Authorization", "Bearer secret-token");
        MockHttpServletResponse res = new MockHttpServletResponse();
        interceptor.preHandle(req, res, new Object());
        ArgumentCaptor<String> keyCap = ArgumentCaptor.forClass(String.class);
        verify(counter).tryAcquire(keyCap.capture(), anyInt(), anyInt());
        assertThat(keyCap.getValue()).contains(":tok:");
        // JWT 明文绝不进入 Redis 计数键，避免凭据通过监控/日志外泄。
        assertThat(keyCap.getValue()).doesNotContain("secret-token");
    }

    @Test
    void TOKEN维度_有OIDC用户上下文时按真实用户sub计数() throws Exception {
        load(rule(1L, "/api/v1/client/feedback/submit", "TOKEN", 3, 60));
        when(counter.tryAcquire(any(), anyInt(), anyInt())).thenReturn(true);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/client/feedback/submit");
        req.addHeader("Authorization", "Bearer secret-token");
        com.dsh.manager.service.auth.AuthContext.set(req,
                new com.dsh.manager.service.auth.OidcPrincipal("user-sub-01", "alice", "Alice",
                        "alice@localhost", "dsh-manager-console", "openid profile email", 0L));
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(req));
        try {
            MockHttpServletResponse res = new MockHttpServletResponse();
            interceptor.preHandle(req, res, new Object());
            ArgumentCaptor<String> keyCap = ArgumentCaptor.forClass(String.class);
            verify(counter).tryAcquire(keyCap.capture(), anyInt(), anyInt());
            assertThat(keyCap.getValue()).contains("sub:user-sub-01");
            assertThat(keyCap.getValue()).doesNotContain("secret-token");
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
            com.dsh.manager.service.auth.AuthContext.clear(req);
        }
    }

    @Test
    void GLOBAL维度_所有请求共享计数键() throws Exception {
        load(rule(2L, "/api/v1/client/**", "GLOBAL", 5, 60));
        when(counter.tryAcquire(any(), anyInt(), anyInt())).thenReturn(true);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/client/feedback/submit");
        MockHttpServletResponse res = new MockHttpServletResponse();
        interceptor.preHandle(req, res, new Object());
        ArgumentCaptor<String> keyCap = ArgumentCaptor.forClass(String.class);
        verify(counter).tryAcquire(keyCap.capture(), anyInt(), anyInt());
        assertThat(keyCap.getValue()).contains(":global");
    }

    @Test
    void 计数键包含API路径_同一客户端不同API独立限额() throws Exception {
        // 同一 CLIENT 维度下，对两个不同 API 规则分别计数
        load(
                rule(20L, "/api/v1/client/feedback/submit", "CLIENT", 3, 60),
                rule(21L, "/api/v1/client/release/list", "CLIENT", 3, 60)
        );
        when(counter.tryAcquire(any(), anyInt(), anyInt())).thenReturn(true);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/client/feedback/submit");
        req.addHeader("X-Client-Id", "client-abc");
        interceptor.preHandle(req, new MockHttpServletResponse(), new Object());
        ArgumentCaptor<String> keyCap = ArgumentCaptor.forClass(String.class);
        verify(counter).tryAcquire(keyCap.capture(), anyInt(), anyInt());
        // 计数键含客户端标识与具体 API 路径，故不同 API 各自独立计数
        assertThat(keyCap.getValue()).contains("client-abc").contains("/api/v1/client/feedback/submit");
    }

    @Test
    void API维度_按接口独立计数() throws Exception {
        load(rule(30L, "/api/v1/client/feedback/submit", "API", 3, 60));
        when(counter.tryAcquire(any(), anyInt(), anyInt())).thenReturn(true);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/client/feedback/submit");
        MockHttpServletResponse res = new MockHttpServletResponse();
        interceptor.preHandle(req, res, new Object());
        ArgumentCaptor<String> keyCap = ArgumentCaptor.forClass(String.class);
        verify(counter).tryAcquire(keyCap.capture(), anyInt(), anyInt());
        assertThat(keyCap.getValue()).contains(":api:").contains("/api/v1/client/feedback/submit");
    }
}
