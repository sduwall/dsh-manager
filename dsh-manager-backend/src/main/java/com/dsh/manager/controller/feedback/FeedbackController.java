package com.dsh.manager.controller.feedback;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.IpUtils;
import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackStatusUpdateRequest;
import com.dsh.manager.domain.dto.FeedbackSubmitRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.FeedbackSubmitVO;
import com.dsh.manager.domain.vo.FeedbackSummaryVO;
import com.dsh.manager.domain.vo.FeedbackVO;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.IdentityOverride;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.feedback.FeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 【用户反馈】反馈提交、查询、详情、状态流转与统计接口。
 *
 * <p>提交接口幂等（{@code fingerprint}）＋限流；IP 取 {@code X-Forwarded-For} 首段
 * （前端集群经 Nginx 反代），解析失败不影响提交。
 *
 * <p>数据可见性按权限分层：
 * <ul>
 *   <li>持有 {@code feedback:manage}（管控端管理员）：可提交、查看全部、流转状态；</li>
 *   <li>普通登录用户：只能查看自己提交的反馈，不能提交、不能流转状态。
 *       桌面客户端反馈走埋点上报链路，不经过本控制器，不受提交权限限制。</li>
 * </ul>
 * 隔离条件由服务端从 token 注入（{@code ownerSub}），前端传参无法绕过。
 */
@RestController
@RequestMapping("/api/v1/client/feedback")
@RequiredArgsConstructor
public class FeedbackController {

    private final FeedbackService feedbackService;
    private final AccessGuard accessGuard;

    /**
     * 当前用户的隔离 sub：管理员返回 null（看全部），普通用户返回自己的 sub（只看自己）。
     * 每次强制写入查询条件，忽略请求体同名字段。
     */
    private String viewerSub() {
        OidcPrincipal principal = accessGuard.current();
        return principal.hasPermission(Permission.FEEDBACK_MANAGE) ? null : principal.stableId();
    }

    private FeedbackQueryCondition scoped(FeedbackQueryCondition cond) {
        FeedbackQueryCondition effective = cond == null ? new FeedbackQueryCondition() : cond;
        effective.setOwnerSub(viewerSub());
        return effective;
    }

    /** 提交反馈（评分必填，其余选填；重复提交返回原记录）。仅管控端管理员可用。 */
    @PostMapping("/submit")
    public ApiResult<FeedbackSubmitVO> submit(@Valid @RequestBody FeedbackSubmitRequest req,
                                              HttpServletRequest request) {
        accessGuard.require(Permission.FEEDBACK_MANAGE);
        // 身份一律以 OIDC token 为准，客户端传的 userId/userName 不参与落库
        IdentityOverride.apply(req, FeedbackSubmitRequest::setUserId, FeedbackSubmitRequest::setUserName);
        return ApiResult.success(feedbackService.submit(req, IpUtils.resolveClientIp(request)));
    }

    /** 反馈列表（普通用户只看自己的，管理员看全部）。 */
    @PostMapping("/list")
    public ApiResult<PageResult<FeedbackVO>> list(@RequestBody(required = false) FeedbackQueryCondition cond) {
        return ApiResult.success(feedbackService.list(scoped(cond)));
    }

    /** 反馈详情（普通用户只能看自己的记录）。 */
    @PostMapping("/detail/{id}")
    public ApiResult<FeedbackVO> detail(@PathVariable Long id) {
        OidcPrincipal principal = accessGuard.current();
        boolean manager = principal.hasPermission(Permission.FEEDBACK_MANAGE);
        return ApiResult.success(feedbackService.detail(id, manager ? null : principal.stableId()));
    }

    /** 统计概览（统计范围与列表筛选条件一致，同样按用户隔离）。 */
    @PostMapping("/summary")
    public ApiResult<FeedbackSummaryVO> summary(@RequestBody(required = false) FeedbackQueryCondition cond) {
        return ApiResult.success(feedbackService.summary(scoped(cond)));
    }

    /** 处理状态流转（PENDING / PROCESSING / DONE）。仅管控端管理员可用。 */
    @PostMapping("/status/{id}")
    public ApiResult<FeedbackVO> updateStatus(@PathVariable Long id,
                                              @Valid @RequestBody FeedbackStatusUpdateRequest req) {
        accessGuard.require(Permission.FEEDBACK_MANAGE);
        return ApiResult.success(feedbackService.updateStatus(id, req.getStatus()));
    }
}
