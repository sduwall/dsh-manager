package com.dsh.manager.service.ratelimit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 本地内存限流计数器单元测试：验证单机限额 = ceil(总量 / 机器数) 与固定窗口语义。
 */
class LocalRateCounterTest {

    @Test
    void 单机限额_按机器数分摊() {
        // 总量 100、3 台机器 -> 单机 ceil(100/3)=34；每台 34 次放行、第 35 次拦截
        LocalRateCounter counter = new LocalRateCounter(3);
        String key = "k";
        int allowed = 0;
        for (int i = 0; i < 34; i++) {
            if (counter.tryAcquire(key, 60, 100)) allowed++;
        }
        assertThat(allowed).isEqualTo(34);
        assertThat(counter.tryAcquire(key, 60, 100)).isFalse();
    }

    @Test
    void 机器数1_等价于全局总量() {
        LocalRateCounter counter = new LocalRateCounter(1);
        String key = "k";
        for (int i = 0; i < 5; i++) {
            assertThat(counter.tryAcquire(key, 60, 5)).isTrue();
        }
        assertThat(counter.tryAcquire(key, 60, 5)).isFalse();
    }

    @Test
    void 不同键独立计数() {
        LocalRateCounter counter = new LocalRateCounter(2);
        assertThat(counter.tryAcquire("a", 60, 4)).isTrue();
        assertThat(counter.tryAcquire("b", 60, 4)).isTrue();
        // a 再次：单机 ceil(4/2)=2 -> 第 2 次放行、第 3 次拦截
        assertThat(counter.tryAcquire("a", 60, 4)).isTrue();
        assertThat(counter.tryAcquire("a", 60, 4)).isFalse();
    }

    @Test
    void 跨窗口后重新计数() throws InterruptedException {
        LocalRateCounter counter = new LocalRateCounter(1);
        String key = "k";
        for (int i = 0; i < 3; i++) {
            assertThat(counter.tryAcquire(key, 1, 3)).isTrue();
        }
        assertThat(counter.tryAcquire(key, 1, 3)).isFalse();
        // 窗口为 1s，等待跨窗口后继续放行
        Thread.sleep(1100);
        assertThat(counter.tryAcquire(key, 1, 3)).isTrue();
    }

    @Test
    void 机器数非法_按1处理() {
        LocalRateCounter counter = new LocalRateCounter(0);
        String key = "k";
        for (int i = 0; i < 3; i++) {
            assertThat(counter.tryAcquire(key, 60, 3)).isTrue();
        }
        assertThat(counter.tryAcquire(key, 60, 3)).isFalse();
    }
}
