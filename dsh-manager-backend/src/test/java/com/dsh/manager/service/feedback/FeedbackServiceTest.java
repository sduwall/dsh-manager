package com.dsh.manager.service.feedback;

import com.dsh.manager.config.FeedbackProperties;
import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackSubmitRequest;
import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.vo.FeedbackSubmitVO;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.FeedbackMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 意见反馈 Service 单元测试：评分档位、幂等、限流、参数校验。
 */
@ExtendWith(MockitoExtension.class)
class FeedbackServiceTest {

    @Mock
    private FeedbackMapper mapper;

    private FeedbackService service;

    @BeforeEach
    void setUp() {
        service = new FeedbackService(mapper, new SecurityAuthProperties(), new FeedbackProperties());
    }

    private FeedbackSubmitRequest request(Integer rating, String content, List<String> issueTypes) {
        FeedbackSubmitRequest req = new FeedbackSubmitRequest();
        req.setRating(rating);
        req.setContent(content);
        req.setIssueTypes(issueTypes);
        req.setSource("WEB");
        req.setContact("zhangsan@example.com");
        req.setClientVersion("0.3.10");
        req.setFingerprint("fp-20260901-001");
        return req;
    }

    @Test
    void submit_正常提交_落库并返回回执() {
        when(mapper.selectByFingerprint(anyString())).thenReturn(null);
        doAnswer(invocation -> {
            Feedback entity = invocation.getArgument(0);
            entity.setId(7L);
            return 1;
        }).when(mapper).insertFeedback(any());

        FeedbackSubmitVO vo = service.submit(request(5, "很好用", List.of()), "10.1.2.3");

        assertThat(vo.getId()).isEqualTo(7L);
        assertThat(vo.isDuplicated()).isFalse();

        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(mapper).insertFeedback(captor.capture());
        Feedback saved = captor.getValue();
        assertThat(saved.getRating()).isEqualTo(5);
        assertThat(saved.getRatingLabel()).isEqualTo("超级赞");
        assertThat(saved.getSource()).isEqualTo("WEB");
        assertThat(saved.getIp()).isEqualTo("10.1.2.3");
        assertThat(saved.getStatus()).isEqualTo("PENDING");
        assertThat(saved.getFingerprint()).isEqualTo("fp-20260901-001");
    }

    @Test
    void submit_低分场景_记录问题类型() {
        when(mapper.selectByFingerprint(anyString())).thenReturn(null);
        doAnswer(invocation -> {
            Feedback entity = invocation.getArgument(0);
            entity.setId(8L);
            return 1;
        }).when(mapper).insertFeedback(any());

        service.submit(request(2, "经常卡顿", List.of("PERF_SLOW", "CRASH")), "10.1.2.3");

        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(mapper).insertFeedback(captor.capture());
        assertThat(captor.getValue().getRatingLabel()).isEqualTo("不满意");
        assertThat(captor.getValue().getIssueTypes()).isEqualTo("PERF_SLOW,CRASH");
    }

    @Test
    void submit_幂等窗口内重复提交_返回原记录且不落库() {
        Feedback existing = new Feedback();
        existing.setId(3L);
        existing.setCreateTime(LocalDateTime.now().minusMinutes(1));
        when(mapper.selectByFingerprint("fp-20260901-001")).thenReturn(existing);

        FeedbackSubmitVO vo = service.submit(request(4, "重复点击", List.of()), "10.1.2.3");

        assertThat(vo.getId()).isEqualTo(3L);
        assertThat(vo.isDuplicated()).isTrue();
        verify(mapper, never()).insertFeedback(any());
    }

    @Test
    void submit_超出幂等窗口_生成新键重新提交() {
        Feedback existed = new Feedback();
        existed.setId(3L);
        existed.setCreateTime(LocalDateTime.now().minusDays(1));
        when(mapper.selectByFingerprint("fp-20260901-001")).thenReturn(existed);
        doAnswer(invocation -> {
            Feedback entity = invocation.getArgument(0);
            entity.setId(9L);
            return 1;
        }).when(mapper).insertFeedback(any());

        FeedbackSubmitVO vo = service.submit(request(4, "隔天再提交", List.of()), "10.1.2.3");

        assertThat(vo.isDuplicated()).isFalse();
        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(mapper).insertFeedback(captor.capture());
        assertThat(captor.getValue().getFingerprint()).isNotEqualTo("fp-20260901-001");
    }

    @Test
    void submit_评分越界_抛40001() {
        assertThatThrownBy(() -> service.submit(request(0, "越界", List.of()), "10.1.2.3"))
                .isInstanceOf(ParamValidateException.class);
        assertThatThrownBy(() -> service.submit(request(6, "越界", List.of()), "10.1.2.3"))
                .isInstanceOf(ParamValidateException.class);
    }

    @Test
    void submit_非法问题类型_抛40001() {
        assertThatThrownBy(() -> service.submit(request(2, "类型非法", List.of("NOT_EXIST")), "10.1.2.3"))
                .isInstanceOf(ParamValidateException.class);
    }

    @Test
    void submit_超长内容_按上限截断() {
        when(mapper.selectByFingerprint(anyString())).thenReturn(null);
        doAnswer(invocation -> {
            Feedback entity = invocation.getArgument(0);
            entity.setId(11L);
            return 1;
        }).when(mapper).insertFeedback(any());

        service.submit(request(5, "很".repeat(800), List.of()), "10.1.2.3");

        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(mapper).insertFeedback(captor.capture());
        assertThat(captor.getValue().getContent()).hasSize(500);
    }

    @Test
    void list_时间格式非法_抛40001() {
        FeedbackQueryCondition cond = new FeedbackQueryCondition();
        cond.setStartTime("2026/09/01");

        assertThatThrownBy(() -> service.list(cond)).isInstanceOf(ParamValidateException.class);
    }
}
