package com.dsh.manager.service.track;

import com.dsh.manager.config.TrackProperties;
import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.entity.TrackEvent;
import com.dsh.manager.repository.FeedbackMapper;
import com.dsh.manager.repository.TrackConsumerOffsetMapper;
import com.dsh.manager.repository.TrackEventMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 用户反馈埋点消费任务单元测试：解析落库口径、位点推进、非法评分丢弃。
 */
@ExtendWith(MockitoExtension.class)
class FeedbackTrackConsumerTest {

    @Mock
    private TrackEventMapper trackEventMapper;
    @Mock
    private TrackConsumerOffsetMapper offsetMapper;
    @Mock
    private FeedbackMapper feedbackMapper;

    private FeedbackTrackConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new FeedbackTrackConsumer(trackEventMapper, offsetMapper, feedbackMapper,
                new ObjectMapper(), new TrackProperties());
    }

    private TrackEvent event(long id, String properties) {
        TrackEvent row = new TrackEvent();
        row.setId(id);
        row.setMessageId("msg-" + id);
        row.setEntryKey("user_feedback");
        row.setUserId("u1");
        row.setUserName("张三");
        row.setTenantId("t1");
        row.setClientIp("10.0.0.1");
        row.setEntryDetail(properties);
        return row;
    }

    @Test
    void consume_shouldWriteFeedbackAndAdvanceOffset() {
        String props = """
                {"rating":2,"content":"启动很慢","issueTypes":["PERF_SLOW","UNKNOWN"],
                 "contact":"a@b.com","clientVersion":"0.3.10","envInfo":"win11","department":"研发部"}
                """;
        when(offsetMapper.selectOffset(FeedbackTrackConsumer.CONSUMER_NAME)).thenReturn(5L);
        when(trackEventMapper.selectAfterId(anyLong(), anyList(), anyInt()))
                .thenReturn(List.of(event(6L, props)));

        int total = consumer.consume();

        assertThat(total).isEqualTo(1);
        verify(offsetMapper).upsertOffset(FeedbackTrackConsumer.CONSUMER_NAME, 6L);

        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(feedbackMapper).insertFeedbackIgnore(captor.capture());
        Feedback saved = captor.getValue();
        assertThat(saved.getRating()).isEqualTo(2);
        assertThat(saved.getRatingLabel()).isEqualTo("不满意");
        assertThat(saved.getContent()).isEqualTo("启动很慢");
        assertThat(saved.getIssueTypes()).isEqualTo("PERF_SLOW");
        assertThat(saved.getSource()).isEqualTo("CLIENT");
        assertThat(saved.getStatus()).isEqualTo("PENDING");
        assertThat(saved.getFingerprint()).isEqualTo("msg-6");
        assertThat(saved.getIp()).isEqualTo("10.0.0.1");
        assertThat(saved.getUserName()).isEqualTo("张三");
        assertThat(saved.getDepartment()).isEqualTo("研发部");
    }

    @Test
    void consume_shouldSkipInvalidRatingButAdvanceOffset() {
        when(offsetMapper.selectOffset(FeedbackTrackConsumer.CONSUMER_NAME)).thenReturn(null);
        when(trackEventMapper.selectAfterId(anyLong(), anyList(), anyInt()))
                .thenReturn(List.of(event(1L, "{\"rating\":9}")));

        int total = consumer.consume();

        assertThat(total).isEqualTo(1);
        verify(feedbackMapper, never()).insertFeedbackIgnore(any());
        verify(offsetMapper).upsertOffset(FeedbackTrackConsumer.CONSUMER_NAME, 1L);
    }

    @Test
    void consume_shouldDoNothingWhenNoNewEvent() {
        when(offsetMapper.selectOffset(FeedbackTrackConsumer.CONSUMER_NAME)).thenReturn(10L);
        when(trackEventMapper.selectAfterId(anyLong(), anyList(), anyInt())).thenReturn(List.of());

        assertThat(consumer.consume()).isZero();
        verify(offsetMapper, never()).upsertOffset(any(), anyLong());
    }

    @Test
    void consume_shouldFallbackRandomFingerprintWhenMessageIdBlank() {
        // 复现隐患：埋点 messageId 为空（客户端未传或传空串）时，消费侧必须兜底随机 UUID，
        // 否则后续反馈会被 uk_fingerprint 重复键（空串冲突）静默吞掉，造成数据丢失。
        TrackEvent blank = new TrackEvent();
        blank.setId(7L);
        blank.setMessageId("");
        blank.setEntryKey("user_feedback");
        blank.setClientIp("10.0.0.2");
        blank.setEntryDetail("{\"rating\":5,\"content\":\"很好\"}");

        when(offsetMapper.selectOffset(FeedbackTrackConsumer.CONSUMER_NAME)).thenReturn(5L);
        when(trackEventMapper.selectAfterId(anyLong(), anyList(), anyInt()))
                .thenReturn(List.of(blank));

        assertThat(consumer.consume()).isEqualTo(1);
        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(feedbackMapper).insertFeedbackIgnore(captor.capture());
        String fp = captor.getValue().getFingerprint();
        assertThat(fp).isNotBlank();   // 非空：不会触发 uk_fingerprint 空串冲突导致丢数据
        assertThat(fp).hasSize(36);    // UUID.randomUUID().toString() 固定 36 位
    }
}
