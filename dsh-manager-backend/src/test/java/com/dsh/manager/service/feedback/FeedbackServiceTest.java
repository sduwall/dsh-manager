package com.dsh.manager.service.feedback;

import com.dsh.manager.config.FeedbackProperties;
import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackSubmitRequest;
import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.vo.FeedbackSubmitVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.FeedbackAttachmentMapper;
import com.dsh.manager.repository.FeedbackMapper;
import com.dsh.manager.repository.FeedbackReplyMapper;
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

    @Mock
    private FeedbackReplyMapper replyMapper;

    @Mock
    private FeedbackAttachmentMapper attachmentMapper;

    private FeedbackService service;

    @BeforeEach
    void setUp() {
        service = new FeedbackService(mapper, new FeedbackProperties(), replyMapper, attachmentMapper,
                org.mockito.Mockito.mock(com.dsh.manager.service.notice.NoticeService.class));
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
    void submit_带反馈类型严重程度模块定位_正确落库() {
        when(mapper.selectByFingerprint(anyString())).thenReturn(null);
        doAnswer(invocation -> {
            Feedback entity = invocation.getArgument(0);
            entity.setId(12L);
            return 1;
        }).when(mapper).insertFeedback(any());

        FeedbackSubmitRequest req = request(2, "登录后白屏", List.of("FUNCTION_ERROR"));
        req.setFeedbackType("ISSUE");
        req.setSeverity("MAJOR");
        req.setModulePath("工作台 / 会话页");
        service.submit(req, "10.1.2.3");

        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(mapper).insertFeedback(captor.capture());
        Feedback saved = captor.getValue();
        assertThat(saved.getFeedbackType()).isEqualTo("ISSUE");
        assertThat(saved.getSeverity()).isEqualTo("MAJOR");
        assertThat(saved.getModulePath()).isEqualTo("工作台 / 会话页");
    }

    @Test
    void submit_非法反馈类型与严重程度_按未选处理不拒绝提交() {
        when(mapper.selectByFingerprint(anyString())).thenReturn(null);
        doAnswer(invocation -> {
            Feedback entity = invocation.getArgument(0);
            entity.setId(13L);
            return 1;
        }).when(mapper).insertFeedback(any());

        FeedbackSubmitRequest req = request(5, "建议", List.of());
        req.setFeedbackType("UNKNOWN_TYPE");
        req.setSeverity("CATASTROPHIC");
        service.submit(req, "10.1.2.3");

        ArgumentCaptor<Feedback> captor = ArgumentCaptor.forClass(Feedback.class);
        verify(mapper).insertFeedback(captor.capture());
        assertThat(captor.getValue().getFeedbackType()).isNull();
        assertThat(captor.getValue().getSeverity()).isNull();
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

    private Feedback ownedFeedback(String userId) {
        Feedback f = new Feedback();
        f.setId(7L);
        f.setRating(5);
        f.setUserId(userId);
        f.setStatus("PENDING");
        return f;
    }

    @Test
    void detail_管理员传null_不过滤归属() {
        when(mapper.selectFeedbackById(7L)).thenReturn(ownedFeedback("u-other"));

        assertThat(service.detail(7L, null).getId()).isEqualTo(7L);
    }

    @Test
    void detail_普通用户看自己的_放行() {
        when(mapper.selectFeedbackById(7L)).thenReturn(ownedFeedback("u-normal-001"));

        assertThat(service.detail(7L, "u-normal-001").getId()).isEqualTo(7L);
    }

    @Test
    void detail_普通用户看别人的_抛反馈不存在() {
        when(mapper.selectFeedbackById(7L)).thenReturn(ownedFeedback("u-someone-else"));

        // 用「反馈不存在」而非「无权限」，避免遍历 id 探测他人反馈是否存在
        assertThatThrownBy(() -> service.detail(7L, "u-normal-001"))
                .isInstanceOf(BizException.class);
    }

    @Test
    void list_隔离条件透传到mapper() {
        FeedbackQueryCondition cond = new FeedbackQueryCondition();
        cond.setOwnerSub("u-normal-001");
        when(mapper.selectFeedbackPage(any(), any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of());
        when(mapper.countFeedback(any(), any())).thenReturn(0L);

        service.list(cond);

        ArgumentCaptor<FeedbackQueryCondition> captor = ArgumentCaptor.forClass(FeedbackQueryCondition.class);
        verify(mapper).selectFeedbackPage(captor.capture(), any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
        assertThat(captor.getValue().getOwnerSub()).isEqualTo("u-normal-001");
    }
}
