package com.dsh.manager.controller.feedback;

import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackStatusUpdateRequest;
import com.dsh.manager.domain.dto.FeedbackSubmitRequest;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.feedback.FeedbackAttachmentService;
import com.dsh.manager.service.feedback.FeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 用户反馈：提交/流转校验 feedback:manage；列表/统计/详情按当前用户 sub 隔离。
 *
 * <p>管理员（有 feedback:manage）ownerSub=null 看全部；普通用户 ownerSub=自己 sub 只看自己。
 * 隔离条件由 Controller 强制注入，忽略请求体传参。
 */
@ExtendWith(MockitoExtension.class)
class FeedbackControllerPermissionTest {

    private static final String USER_SUB = "u-normal-001";

    @Mock
    private FeedbackService feedbackService;
    @Mock
    private FeedbackAttachmentService feedbackAttachmentService;
    @Mock
    private AccessGuard accessGuard;

    private FeedbackController controller;

    private OidcPrincipal normalUser() {
        return new OidcPrincipal(USER_SUB, "zhangsan", "张三", "zs@example.com",
                "dsh-manager-console", "openid", System.currentTimeMillis() / 1000 + 3600,
                List.of("USER"), List.of());
    }

    private OidcPrincipal manager() {
        return new OidcPrincipal("u-admin-001", "admin", "管理员", "admin@example.com",
                "dsh-manager-console", "openid", System.currentTimeMillis() / 1000 + 3600,
                List.of(Permission.ROLE_ADMIN), List.of(Permission.FEEDBACK_MANAGE));
    }

    @BeforeEach
    void setUp() {
        controller = new FeedbackController(feedbackService, feedbackAttachmentService, accessGuard);
    }

    // ---------- 提交：任意登录用户可提交；流转/回复：必须 feedback:manage ----------

    @Test
    void submit_普通用户可提交且来源强制为客户端() {
        when(accessGuard.current()).thenReturn(normalUser());
        when(accessGuard.isConsoleClient(any())).thenReturn(false);
        FeedbackSubmitRequest req = new FeedbackSubmitRequest();
        req.setRating(5);
        req.setSource("WEB"); // 客户端伪造来源应被覆盖

        controller.submit(req, (HttpServletRequest) null);

        verify(accessGuard, never()).require(any());
        assertThat(req.getSource()).isEqualTo("CLIENT");
        verify(feedbackService).submit(any(), isNull());
    }

    @Test
    void submit_管控端来源为WEB() {
        when(accessGuard.current()).thenReturn(manager());
        when(accessGuard.isConsoleClient(any())).thenReturn(true);
        FeedbackSubmitRequest req = new FeedbackSubmitRequest();
        req.setRating(5);
        req.setSource("CLIENT");

        controller.submit(req, (HttpServletRequest) null);

        assertThat(req.getSource()).isEqualTo("WEB");
        verify(feedbackService).submit(any(), isNull());
    }

    @Test
    void updateStatus_校验反馈管理权限() {
        FeedbackStatusUpdateRequest req = new FeedbackStatusUpdateRequest();
        req.setStatus("DONE");
        controller.updateStatus(7L, req);

        verify(accessGuard).require(Permission.FEEDBACK_MANAGE);
        verify(feedbackService).updateStatus(7L, "DONE");
    }

    // ---------- 列表 / 统计：注入 ownerSub 隔离 ----------

    @Test
    void list_普通用户_注入自己sub隔离() {
        when(accessGuard.current()).thenReturn(normalUser());
        FeedbackQueryCondition cond = new FeedbackQueryCondition();
        // 即使前端伪造 ownerSub，也会被服务端覆盖
        cond.setOwnerSub("someone-else");

        controller.list(cond);

        assertThat(cond.getOwnerSub()).isEqualTo(USER_SUB);
        verify(feedbackService).list(cond);
    }

    @Test
    void list_管理员_ownerSub为null看全部() {
        when(accessGuard.current()).thenReturn(manager());
        FeedbackQueryCondition cond = new FeedbackQueryCondition();
        cond.setOwnerSub("someone-else");

        controller.list(cond);

        assertThat(cond.getOwnerSub()).isNull();
        verify(feedbackService).list(cond);
    }

    @Test
    void list_空请求体_也会注入隔离条件() {
        when(accessGuard.current()).thenReturn(normalUser());

        controller.list(null);

        ArgumentCaptor<FeedbackQueryCondition> captor = ArgumentCaptor.forClass(FeedbackQueryCondition.class);
        verify(feedbackService).list(captor.capture());
        assertThat(captor.getValue().getOwnerSub()).isEqualTo(USER_SUB);
    }

    @Test
    void summary_普通用户_注入同样隔离条件() {
        when(accessGuard.current()).thenReturn(normalUser());
        FeedbackQueryCondition cond = new FeedbackQueryCondition();

        controller.summary(cond);

        assertThat(cond.getOwnerSub()).isEqualTo(USER_SUB);
        verify(feedbackService).summary(cond);
    }

    // ---------- 详情：传 viewerSub 做归属校验 ----------

    @Test
    void detail_普通用户_传自己sub做归属校验() {
        when(accessGuard.current()).thenReturn(normalUser());

        controller.detail(7L);

        verify(feedbackService).detail(7L, USER_SUB);
    }

    @Test
    void detail_管理员_传null看全部() {
        when(accessGuard.current()).thenReturn(manager());

        controller.detail(7L);

        verify(feedbackService).detail(eq(7L), isNull());
    }

    @Test
    void reply_校验反馈管理权限() {
        when(accessGuard.require(Permission.FEEDBACK_MANAGE)).thenReturn(manager());
        com.dsh.manager.domain.dto.FeedbackReplyRequest req =
                new com.dsh.manager.domain.dto.FeedbackReplyRequest();
        req.setContent("已处理");

        controller.reply(7L, req);

        verify(accessGuard).require(Permission.FEEDBACK_MANAGE);
        verify(feedbackService).replyByAdmin(7L, "已处理", "u-admin-001", "管理员");
    }

    @Test
    void followup_普通用户用自己sub追评() {
        when(accessGuard.current()).thenReturn(normalUser());
        com.dsh.manager.domain.dto.FeedbackReplyRequest req =
                new com.dsh.manager.domain.dto.FeedbackReplyRequest();
        req.setContent("再补充一点");

        controller.followup(7L, req);

        verify(accessGuard, never()).require(any());
        verify(feedbackService).replyByUser(7L, "再补充一点", USER_SUB, "张三");
    }

    @Test
    void 查询接口_不调用require权限校验() {
        when(accessGuard.current()).thenReturn(normalUser());
        controller.list(null);
        controller.summary(null);
        controller.detail(7L);

        verify(accessGuard, never()).require(any());
    }
}
