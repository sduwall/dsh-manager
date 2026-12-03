package com.dsh.manager.service.compat;

import com.dsh.manager.domain.dto.CompatFixProposal;
import com.dsh.manager.domain.dto.CompatFixReviewRequest;
import com.dsh.manager.domain.dto.CompatFixSubmitRequest;
import com.dsh.manager.domain.entity.CompatFixEvent;
import com.dsh.manager.domain.entity.CompatFixReporter;
import com.dsh.manager.domain.entity.CompatFixRequest;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.vo.CompatFixVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.repository.CompatFixEventMapper;
import com.dsh.manager.repository.CompatFixReporterMapper;
import com.dsh.manager.repository.CompatFixRequestMapper;
import com.dsh.manager.repository.ProfileAssetMapper;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.notice.NoticeService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** {@link CompatFixService}：上报幂等、状态机、审核生效。 */
@ExtendWith(MockitoExtension.class)
class CompatFixServiceTest {

    @Mock private CompatFixRequestMapper requestMapper;
    @Mock private CompatFixEventMapper eventMapper;
    @Mock private CompatFixReporterMapper reporterMapper;
    @Mock private ProfileAssetMapper profileAssetMapper;
    @Mock private RecipeMapper recipeMapper;
    @Mock private WorkspaceMapper workspaceMapper;

    private CompatFixService service;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        // 生效执行器是独立 bean（REQUIRES_NEW 事务），测试里用真实实现 + mock 的 mapper，
        // 才能验证到「替换规格、改区间」这一步。
        CompatFixApplyService applyService =
                new CompatFixApplyService(profileAssetMapper, recipeMapper, workspaceMapper);
        service = new CompatFixService(requestMapper, eventMapper, reporterMapper,
                applyService, objectMapper, mock(NoticeService.class));
    }

    private CompatFixSubmitRequest submit(String targetCode, String runtime) {
        CompatFixSubmitRequest req = new CompatFixSubmitRequest();
        req.setTargetType("RECIPE");
        req.setTargetCode(targetCode);
        req.setRuntimeVersion(runtime);
        req.setClientId("AA-BB-CC");
        CompatFixSubmitRequest.Issue issue = new CompatFixSubmitRequest.Issue();
        issue.setSpec("@deepseek-ai/dsh-web-app@0.2.0-rc.2");
        issue.setRequiredRange("=0.2.0-rc.2");
        issue.setTargetRange(">=0.2.0-rc.2 <0.2.1");
        req.getIssues().add(issue);
        return req;
    }

    private CompatFixSubmitRequest.Issue issue(String spec, String requiredRange) {
        CompatFixSubmitRequest.Issue issue = new CompatFixSubmitRequest.Issue();
        issue.setSpec(spec);
        issue.setRequiredRange(requiredRange);
        return issue;
    }

    private OidcPrincipal admin() {
        return new OidcPrincipal("admin-sub", "admin", "管理员", "a@b.c", "console", "openid", 1L,
                List.of("ADMIN"), List.of("compat:fix:review"));
    }

    @Test
    void firstReportOpensPendingWithSuggestedPatches() {
        when(requestMapper.selectOne(any())).thenReturn(null);
        CompatFixVO vo = service.submit(submit("web-workbench", "0.2.2-rc.5"));

        assertEquals("PENDING", vo.getStatus());
        assertEquals(1, vo.getReportCount());
        assertEquals("@deepseek-ai/dsh-web-app@0.2.2-rc.5", vo.getProposal().getAssetPatches().get(0).getToSpec());
        assertEquals(">=0.2.2-rc.5 <0.3.0", vo.getProposal().getTargetRange());

        ArgumentCaptor<CompatFixRequest> row = ArgumentCaptor.forClass(CompatFixRequest.class);
        verify(requestMapper).insert(row.capture());
        // 新单默认带 7 天待审期限，过期由 expireStale 自动作废。
        assertTrue(row.getValue().getExpireTime().isAfter(LocalDateTime.now().plusDays(6)));
        verify(eventMapper).insert(any(CompatFixEvent.class));
    }

    @Test
    void repeatedReportOnPendingOnlyBumpsCount() {
        CompatFixRequest existing = pendingRow("PENDING", 1);
        when(requestMapper.selectOne(any())).thenReturn(existing);

        CompatFixVO vo = service.submit(submit("web-workbench", "0.2.2-rc.5"));

        assertEquals("PENDING", vo.getStatus());
        assertEquals(2, vo.getReportCount());
        // 更新两次：一次是工单本体，一次回写「受影响设备数」。
        verify(requestMapper, org.mockito.Mockito.atLeastOnce()).updateById(existing);
        verify(requestMapper, times(0)).insert(any(CompatFixRequest.class));
    }

    @Test
    void sameIssueFromDifferentClientsMergesIntoSingleTicket() {
        // 第二台机器上报：日志原文、条目顺序、大小写都不同，但根因相同 → 不应开新单。
        CompatFixRequest existing = pendingRow("PENDING", 1);
        existing.setId(30L);
        existing.setDetectedIssues(writeJson(List.of(
                issue(" @DeepSeek-AI/dsh-web-app@0.2.0-rc.2 ", "=0.2.0-RC.2"))));
        when(requestMapper.selectOne(any())).thenReturn(null);
        when(requestMapper.selectList(any())).thenReturn(List.of(existing));
        when(reporterMapper.selectCount(any())).thenReturn(1L);

        CompatFixSubmitRequest second = submit("web-workbench", "0.2.2-rc.5");
        second.setClientId("DD-EE-FF");
        second.getIssues().get(0).setErrorMessage("另一台机器的日志路径 /Users/bob/...");

        CompatFixVO vo = service.submit(second);

        assertEquals(2, vo.getReportCount());
        assertEquals(1, vo.getAffectedClients());
        // 没有新开单，而是把历史单收敛到规范指纹后继续累加。
        verify(requestMapper, times(0)).insert(any(CompatFixRequest.class));
        assertFalse(existing.getFingerprint() == null || existing.getFingerprint().isBlank());
    }

    @Test
    void duplicatePendingTicketsAreMergedAndSiblingWithdrawn() {
        CompatFixRequest keep = pendingRow("PENDING", 1);
        keep.setId(40L);
        CompatFixRequest sibling = pendingRow("PENDING", 2);
        sibling.setId(41L);
        when(requestMapper.selectOne(any())).thenReturn(null);
        when(requestMapper.selectList(any())).thenReturn(List.of(keep, sibling));

        service.submit(submit("web-workbench", "0.2.2-rc.5"));

        // 报告次数是 keep 1 + sibling 2 + 本次 1；被合并的那张落 WITHDRAWN，不删数据。
        assertEquals(4, keep.getReportCount());
        assertEquals("WITHDRAWN", sibling.getStatus());
        verify(eventMapper, org.mockito.Mockito.atLeast(3)).insert(any(CompatFixEvent.class));
    }

    @Test
    void sameDeviceReportIsCountedOnceInReporters() {
        CompatFixRequest existing = pendingRow("PENDING", 1);
        existing.setId(50L);
        when(requestMapper.selectOne(any())).thenReturn(existing);
        CompatFixReporter reporter = new CompatFixReporter();
        reporter.setRequestId(50L);
        reporter.setClientId("AA-BB-CC");
        reporter.setReportCount(1);
        when(reporterMapper.selectOne(any())).thenReturn(reporter);
        when(reporterMapper.selectCount(any())).thenReturn(1L);

        service.submit(submit("web-workbench", "0.2.2-rc.5"));

        // 同一台机器再报：只有该设备的计数 +1，设备数仍是 1。
        assertEquals(2, reporter.getReportCount());
        verify(reporterMapper).updateById(reporter);
        verify(reporterMapper, times(0)).insert(any(CompatFixReporter.class));
    }

    @Test
    void rejectedTicketReopensAsPending() {
        CompatFixRequest existing = pendingRow("REJECTED", 3);
        when(requestMapper.selectOne(any())).thenReturn(existing);

        CompatFixVO vo = service.submit(submit("web-workbench", "0.2.2-rc.5"));

        assertEquals("PENDING", vo.getStatus());
        assertEquals(4, vo.getReportCount());
        // 重新开单也要刷新期限，否则新单直接过期。
        assertTrue(existing.getExpireTime().isAfter(LocalDateTime.now().plusDays(6)));
    }

    @Test
    void approveAppliesPatchAndReachesApplied() {
        CompatFixRequest row = pendingRow("PENDING", 1);
        row.setId(11L);
        row.setProposal(writeJson(proposal()));
        when(requestMapper.selectById(11L)).thenReturn(row);

        Recipe recipe = new Recipe();
        recipe.setId(7L);
        recipe.setRecipeCode("web-workbench");
        when(recipeMapper.selectOne(any())).thenReturn(recipe);
        when(profileAssetMapper.update(any(), any())).thenReturn(1);
        when(recipeMapper.update(any(), any())).thenReturn(1);

        CompatFixReviewRequest review = new CompatFixReviewRequest();
        review.setAction("APPROVE");
        review.setComment("按建议升级");
        CompatFixVO vo = service.review(11L, review, admin());

        assertEquals("APPLIED", vo.getStatus());
        assertTrue(vo.getAppliedSummary().contains("替换安装规格"));
        assertEquals("admin-sub", vo.getReviewerSub());
        verify(eventMapper, times(2)).insert(any(CompatFixEvent.class));
    }

    @Test
    void applyFailureKeepsTicketRetryableInsteadOfThrowing() {
        // 目标配方已被删除：批准能盖章，但数据改不了 → 必须落 APPLY_FAILED，不能假装已生效。
        CompatFixRequest row = pendingRow("PENDING", 1);
        row.setId(60L);
        row.setProposal(writeJson(proposal()));
        when(requestMapper.selectById(60L)).thenReturn(row);
        when(recipeMapper.selectOne(any())).thenReturn(null);

        CompatFixReviewRequest review = new CompatFixReviewRequest();
        review.setAction("APPROVE");

        CompatFixVO vo = service.review(60L, review, admin());

        assertEquals("APPLY_FAILED", vo.getStatus());
        assertTrue(vo.getAppliedSummary().contains("生效失败"));
        // 只有批准那一次流转写入，失败轨迹也记了，但不是 APPLIED。
        assertFalse(vo.getStatus().equals("APPLIED"));
    }

    @Test
    void cannotApproveAlreadyAppliedTicket() {
        CompatFixRequest row = pendingRow("APPLIED", 1);
        row.setId(12L);
        when(requestMapper.selectById(12L)).thenReturn(row);

        CompatFixReviewRequest review = new CompatFixReviewRequest();
        review.setAction("APPROVE");

        BizException e = assertThrows(BizException.class, () -> service.review(12L, review, admin()));
        assertEquals(40909, e.getErrorCode().getCode());
        assertFalse(e.getMessage().contains("生效"));
    }

    @Test
    void rejectOnlyChangesStatus() {
        CompatFixRequest row = pendingRow("PENDING", 1);
        row.setId(13L);
        when(requestMapper.selectById(13L)).thenReturn(row);

        CompatFixReviewRequest review = new CompatFixReviewRequest();
        review.setAction("REJECT");
        review.setComment("目标是给旧运行时用的，不改");
        CompatFixVO vo = service.review(13L, review, admin());

        assertEquals("REJECTED", vo.getStatus());
        assertEquals("目标是给旧运行时用的，不改", vo.getReviewComment());
        verify(profileAssetMapper, times(0)).update(any(), any());
    }

    @Test
    void stalePendingTicketsExpire() {
        CompatFixRequest row = pendingRow("PENDING", 1);
        row.setExpireTime(LocalDateTime.now().minusDays(1));
        when(requestMapper.selectList(any())).thenReturn(List.of(row));

        assertEquals(1, service.expireStale());
        assertEquals("EXPIRED", row.getStatus());
        verify(eventMapper).insert(any(CompatFixEvent.class));
    }

    @Test
    void invalidProposalRangeIsRefused() {
        CompatFixRequest row = pendingRow("PENDING", 1);
        row.setId(14L);
        row.setProposal(writeJson(proposal()));
        when(requestMapper.selectById(14L)).thenReturn(row);

        CompatFixReviewRequest review = new CompatFixReviewRequest();
        review.setAction("APPROVE");
        CompatFixProposal amended = new CompatFixProposal();
        amended.setTargetRange(">=abc"); // 非法区间
        review.setProposal(amended);

        assertThrows(BizException.class, () -> service.review(14L, review, admin()));
        verify(profileAssetMapper, times(0)).update(any(), any());
    }

    private CompatFixRequest pendingRow(String status, int count) {
        CompatFixRequest row = new CompatFixRequest();
        row.setStatus(status);
        row.setTargetType("RECIPE");
        row.setTargetCode("web-workbench");
        row.setRuntimeVersion("0.2.2-rc.5");
        row.setReportCount(count);
        // 历史单都带冲突明细；留空会让语义比对永远不等，等于给自己造重复单。
        row.setDetectedIssues(writeJson(List.of(
                issue("@deepseek-ai/dsh-web-app@0.2.0-rc.2", "=0.2.0-rc.2"))));
        row.setExpireTime(LocalDateTime.now().plusDays(7));
        row.setCreateTime(LocalDateTime.now());
        row.setUpdateTime(LocalDateTime.now());
        row.setAppliedSummary("");
        return row;
    }

    private CompatFixProposal proposal() {
        CompatFixProposal p = new CompatFixProposal();
        CompatFixProposal.Patch patch = new CompatFixProposal.Patch();
        patch.setFromSpec("@deepseek-ai/dsh-web-app@0.2.0-rc.2");
        patch.setToSpec("@deepseek-ai/dsh-web-app@0.2.2-rc.5");
        p.getAssetPatches().add(patch);
        p.setTargetRange(">=0.2.2-rc.5 <0.2.3");
        return p;
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
