package com.dsh.manager.domain.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 反馈状态机：PENDING → PROCESSING → DONE，DONE 重开回 PROCESSING。
 */
class FeedbackStatusTransitionTest {

    @Test
    void pending_允许接单与直接关单() {
        assertThat(FeedbackStatus.PENDING.canTransitionTo(FeedbackStatus.PROCESSING)).isTrue();
        assertThat(FeedbackStatus.PENDING.canTransitionTo(FeedbackStatus.DONE)).isTrue();
        assertThat(FeedbackStatus.PENDING.canTransitionTo(FeedbackStatus.PENDING)).isTrue();
    }

    @Test
    void processing_允许完成与退回() {
        assertThat(FeedbackStatus.PROCESSING.canTransitionTo(FeedbackStatus.DONE)).isTrue();
        assertThat(FeedbackStatus.PROCESSING.canTransitionTo(FeedbackStatus.PENDING)).isTrue();
    }

    @Test
    void done_只允许重开为处理中() {
        assertThat(FeedbackStatus.DONE.canTransitionTo(FeedbackStatus.PROCESSING)).isTrue();
        assertThat(FeedbackStatus.DONE.canTransitionTo(FeedbackStatus.PENDING)).isFalse();
    }

    @Test
    void d_不允许回退到待处理() {
        // DONE → PENDING 必须经 PROCESSING 中转，避免跳过处理态
        assertThat(FeedbackStatus.DONE.canTransitionTo(FeedbackStatus.PENDING)).isFalse();
    }

    @Test
    void 未知目标状态_拒绝() {
        assertThat(FeedbackStatus.PENDING.canTransitionTo(null)).isFalse();
    }
}
