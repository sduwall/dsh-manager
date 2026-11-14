package com.dsh.manager.controller.report;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.service.auth.IdentityOverride;
import com.dsh.manager.service.report.ReportDispatchService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 客户端状态上报接口（需求第 6 节）。
 *
 * <p>{@code POST /api/v1/client/session/report}
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/client/session")
public class ReportController {

    private final ReportDispatchService dispatchService;

    /**
     * 上报客户端状态（LOGIN/HEARTBEAT/CLOSE）。apiKey 仅作上报信息字段落库审计，可不填。
     */
    @PostMapping("/report")
    public ApiResult<Void> report(@Valid @RequestBody ReportRequest req) {
        // 身份一律以 OIDC token 为准，客户端传的 userId/userName 不参与落库
        IdentityOverride.apply(req, ReportRequest::setUserId, ReportRequest::setUserName);
        dispatchService.dispatch(req);
        return ApiResult.success();
    }
}
