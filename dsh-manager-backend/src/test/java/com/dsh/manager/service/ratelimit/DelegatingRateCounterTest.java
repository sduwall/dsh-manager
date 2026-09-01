package com.dsh.manager.service.ratelimit;

import com.dsh.manager.config.RateLimitProperties;
import com.dsh.manager.domain.entity.GlobalRateLimitSetting;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 调度计数器单元测试：验证按请求运行时在 Redis / DB / LOCAL 间正确路由，
 * 且本地兜底按设置中的 node-count 分摊限额。
 */
class DelegatingRateCounterTest {

    private final RateLimitProperties props = new RateLimitProperties(); // fallback=DB, nodeCount=1

    private GlobalRateLimitSetting setting(String fallback, Integer nodeCount) {
        GlobalRateLimitSetting s = new GlobalRateLimitSetting();
        s.setFallback(fallback);
        s.setNodeCount(nodeCount);
        return s;
    }

    @Test
    void redis可用_走Redis() {
        RedisRateCounter redis = mock(RedisRateCounter.class);
        when(redis.tryAcquire("k", 60, 10)).thenReturn(true);
        ObjectProvider<RedisRateCounter> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);

        RateLimitSettingCache cache = mock(RateLimitSettingCache.class);
        DelegatingRateCounter counter = new DelegatingRateCounter(provider, mock(DbRateCounter.class),
                new LocalRateCounter(), cache, props);

        assertThat(counter.tryAcquire("k", 60, 10)).isTrue();
        verify(redis).tryAcquire("k", 60, 10);
    }

    @Test
    void redis不可用_设置LOCAL_走本地并按机器数分摊() {
        ObjectProvider<RedisRateCounter> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        RateLimitSettingCache cache = mock(RateLimitSettingCache.class);
        when(cache.get()).thenReturn(setting("LOCAL", 3));

        LocalRateCounter local = spy(new LocalRateCounter());
        DelegatingRateCounter counter = new DelegatingRateCounter(provider, mock(DbRateCounter.class),
                local, cache, props);

        counter.tryAcquire("k", 60, 100);
        // 本地兜底应收到运行时 node-count=3（而非 yaml 默认 1）
        verify(local).tryAcquire(eq("k"), eq(60), eq(100), eq(3));
    }

    @Test
    void redis不可用_设置DB_走数据库() {
        ObjectProvider<RedisRateCounter> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        RateLimitSettingCache cache = mock(RateLimitSettingCache.class);
        when(cache.get()).thenReturn(setting("DB", 1));

        DbRateCounter db = mock(DbRateCounter.class);
        when(db.tryAcquire("k", 60, 10)).thenReturn(false);
        DelegatingRateCounter counter = new DelegatingRateCounter(provider, db, new LocalRateCounter(), cache, props);

        assertThat(counter.tryAcquire("k", 60, 10)).isFalse();
        verify(db).tryAcquire("k", 60, 10);
    }

    @Test
    void 设置为空_兜底走数据库() {
        ObjectProvider<RedisRateCounter> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        RateLimitSettingCache cache = mock(RateLimitSettingCache.class);
        when(cache.get()).thenReturn(null); // 极端：缓存未加载

        DbRateCounter db = mock(DbRateCounter.class);
        when(db.tryAcquire(any(), anyInt(), anyInt())).thenReturn(true);
        DelegatingRateCounter counter = new DelegatingRateCounter(provider, db, new LocalRateCounter(), cache, props);

        assertThat(counter.tryAcquire("k", 60, 10)).isTrue();
        verify(db).tryAcquire(any(), anyInt(), anyInt());
    }
}
