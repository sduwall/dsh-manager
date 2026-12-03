package com.dsh.manager.service.feedback;

import com.dsh.manager.config.FeedbackProperties;
import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.entity.FeedbackReply;
import com.dsh.manager.domain.enums.FeedbackSenderType;
import com.dsh.manager.domain.vo.FeedbackReplyVO;
import com.dsh.manager.domain.vo.FeedbackVO;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 反馈回复闭环：管理员回复自动接单、用户追评自动重开、归属隔离、对话流组装。
 */
@ExtendWith(MockitoExtension.class)
class FeedbackReplyTest {

    @Mock
    private FeedbackMapper feedbackMapper;
    @Mock
    private FeedbackReplyMapper replyMapper;
    @Mock
    private FeedbackAttachmentMapper attachmentMapper;

    private FeedbackService service;

    @BeforeEach
    void setUp() {
        service = new FeedbackService(feedbackMapper, new FeedbackProperties(), replyMapper, attachmentMapper,
                org.mockito.Mockito.mock(com.dsh.manager.service.notice.NoticeService.class));
    }

    private Feedback feedback(String status, String userId) {
        Feedback f = new Feedback();
        f.setId(7L);
        f.setRating(4);
        f.setStatus(status);
        f.setUserId(userId);
        return f;
    }

    private void onInsert() {
        org.mockito.Mockito.doAnswer(invocation -> {
            FeedbackReply r = invocation.getArgument(0);
            r.setId(100L);
            return 1;
        }).when(replyMapper).insertReply(any());
    }

    @Test
    void 管理员回复_自动接单并写ADMIN消息() {
        when(feedbackMapper.selectFeedbackById(7L)).thenReturn(feedback("PENDING", "u-1"));
        onInsert();

        FeedbackReplyVO vo = service.replyByAdmin(7L, "已收到，正在处理", "admin-1", "管理员");

        assertThat(vo.getSenderType()).isEqualTo(FeedbackSenderType.ADMIN.name());
        assertThat(vo.getContent()).isEqualTo("已收到，正在处理");
        // PENDING → PROCESSING 自动接单
        verify(feedbackMapper).updateFeedbackStatus(7L, "PROCESSING", "system");
        // ADMIN 消息 + SYSTEM 轨迹
        verify(replyMapper, org.mockito.Mockito.times(2)).insertReply(any());
    }

    @Test
    void 管理员回复_处理中不再重复流转状态() {
        when(feedbackMapper.selectFeedbackById(7L)).thenReturn(feedback("PROCESSING", "u-1"));
        onInsert();

        service.replyByAdmin(7L, "补充说明", "admin-1", "管理员");

        verify(feedbackMapper, never()).updateFeedbackStatus(any(), anyString(), anyString());
        verify(replyMapper, org.mockito.Mockito.times(1)).insertReply(any());
    }

    @Test
    void 用户追评_已处理自动重开并写USER消息() {
        when(feedbackMapper.selectFeedbackById(7L)).thenReturn(feedback("DONE", "u-1"));
        onInsert();

        FeedbackReplyVO vo = service.replyByUser(7L, "还有个问题", "u-1", "张三");

        assertThat(vo.getSenderType()).isEqualTo(FeedbackSenderType.USER.name());
        assertThat(vo.isMine()).isTrue();
        verify(feedbackMapper).updateFeedbackStatus(7L, "PROCESSING", "system");
        verify(replyMapper, org.mockito.Mockito.times(2)).insertReply(any());
    }

    @Test
    void 用户追评他人反馈_拒绝() {
        when(feedbackMapper.selectFeedbackById(7L)).thenReturn(feedback("PENDING", "u-other"));

        assertThatThrownBy(() -> service.replyByUser(7L, "越权追评", "u-1", "张三"))
                .isInstanceOf(BizException.class);
        verify(replyMapper, never()).insertReply(any());
    }

    @Test
    void 空回复内容_拒绝() {
        when(feedbackMapper.selectFeedbackById(7L)).thenReturn(feedback("PENDING", "u-1"));

        assertThatThrownBy(() -> service.replyByAdmin(7L, "   ", "admin-1", "管理员"))
                .isInstanceOf(ParamValidateException.class);
    }

    @Test
    void 详情_按时间正序返回对话流并标记mine() {
        when(feedbackMapper.selectFeedbackById(7L)).thenReturn(feedback("PROCESSING", "u-1"));
        FeedbackReply userMsg = new FeedbackReply();
        userMsg.setId(1L);
        userMsg.setFeedbackId(7L);
        userMsg.setSenderType(FeedbackSenderType.USER.name());
        userMsg.setSenderId("u-1");
        userMsg.setContent("我要反馈");
        FeedbackReply adminMsg = new FeedbackReply();
        adminMsg.setId(2L);
        adminMsg.setFeedbackId(7L);
        adminMsg.setSenderType(FeedbackSenderType.ADMIN.name());
        adminMsg.setSenderId("admin-1");
        adminMsg.setContent("收到");
        when(replyMapper.selectByFeedbackId(7L)).thenReturn(List.of(userMsg, adminMsg));

        FeedbackVO vo = service.detail(7L, "u-1");

        assertThat(vo.getReplies()).hasSize(2);
        assertThat(vo.getReplies().get(0).getContent()).isEqualTo("我要反馈");
        assertThat(vo.getReplies().get(0).isMine()).isTrue();
        assertThat(vo.getReplies().get(1).isMine()).isFalse();
        assertThat(vo.getReplyCount()).isEqualTo(2);
    }

    @Test
    void 状态非法流转_拒绝且不留轨迹() {
        when(feedbackMapper.selectFeedbackById(7L)).thenReturn(feedback("DONE", "u-1"));

        assertThatThrownBy(() -> service.updateStatus(7L, "PENDING"))
                .isInstanceOf(ParamValidateException.class);
        verify(feedbackMapper, never()).updateFeedbackStatus(any(), anyString(), anyString());
        verify(replyMapper, never()).insertReply(any());
    }

    @Test
    void 状态合法流转_写SYSTEM轨迹() {
        when(feedbackMapper.selectFeedbackById(7L)).thenReturn(feedback("PENDING", "u-1"));
        onInsert();

        service.updateStatus(7L, "PROCESSING");

        verify(feedbackMapper).updateFeedbackStatus(7L, "PROCESSING", "system");
        ArgumentCaptor<FeedbackReply> captor = ArgumentCaptor.forClass(FeedbackReply.class);
        verify(replyMapper, atLeastOnce()).insertReply(captor.capture());
        assertThat(captor.getValue().getSenderType()).isEqualTo(FeedbackSenderType.SYSTEM.name());
    }
}
