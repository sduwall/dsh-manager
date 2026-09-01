package com.dsh.manager.controller.feedback;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.IpUtils;
import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackSubmitRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.FeedbackSubmitVO;
import com.dsh.manager.domain.vo.FeedbackVO;
import com.dsh.manager.service.feedback.FeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 【设置 - 意见反馈】反馈提交与查询接口。
 *
 * <p>提交接口幂等（{@code fingerprint}）＋限流；IP 取 {@code X-Forwarded-For} 首段
 * （前端集群经 Nginx 反代），解析失败不影响提交。
 */
@RestController
@RequestMapping("/api/v1/client/feedback")
@RequiredArgsConstructor
public class FeedbackController {

    private final FeedbackService feedbackService;

    /** 提交反馈（评分必填，其余选填；重复提交返回原记录）。 */
    @PostMapping("/submit")
    public ApiResult<FeedbackSubmitVO> submit(@Valid @RequestBody FeedbackSubmitRequest req,
                                              HttpServletRequest request) {
        return ApiResult.success(feedbackService.submit(req, IpUtils.resolveClientIp(request)));
    }

    /** 反馈列表（管理端分页查询）。 */
    @PostMapping("/list")
    public ApiResult<PageResult<FeedbackVO>> list(@RequestBody(required = false) FeedbackQueryCondition cond) {
        return ApiResult.success(feedbackService.list(cond == null ? new FeedbackQueryCondition() : cond));
    }
}
