package com.dsh.manager.controller.query;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.ExceptionQueryCondition;
import com.dsh.manager.domain.dto.OnlineQueryCondition;
import com.dsh.manager.domain.dto.PageQuery;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.vo.OnlineSummaryVO;
import com.dsh.manager.domain.vo.TimelineResult;
import com.dsh.manager.service.query.ExceptionQueryService;
import com.dsh.manager.service.query.OnlineQueryService;
import com.dsh.manager.service.query.SessionQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

/**
 * 查询接口：实时在线列表/概览、会话详情/时序、异常会话列表（复用上报鉴权体系，见 T22）。
 */
@RestController
@RequestMapping("/api/v1/client/session/query")
@RequiredArgsConstructor
public class QueryController {

    private final OnlineQueryService onlineQueryService;
    private final SessionQueryService sessionQueryService;
    private final ExceptionQueryService exceptionQueryService;

    /** 实时在线列表（分页 + 多维筛选）。 */
    @GetMapping("/online")
    public ApiResult<PageResult<ClientSessionReport>> online(OnlineQueryCondition cond) {
        return ApiResult.success(onlineQueryService.listOnline(cond));
    }

    /** 在线统计概览（在线总数 + 按租户/部门/版本聚合）。 */
    @GetMapping("/online/summary")
    public ApiResult<OnlineSummaryVO> onlineSummary() {
        return ApiResult.success(onlineQueryService.summary());
    }

    /** 异常会话列表（TIMEOUT 或 exceptionInfo 非空）。 */
    @GetMapping("/exceptions")
    public ApiResult<PageResult<ClientSessionReport>> exceptions(ExceptionQueryCondition cond) {
        return ApiResult.success(exceptionQueryService.listExceptions(cond));
    }

    /** 会话主表详情。 */
    @GetMapping("/{clientId}/{loginTime}")
    public ApiResult<ClientSessionReport> detail(
            @PathVariable String clientId,
            @PathVariable @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime loginTime) {
        return ApiResult.success(sessionQueryService.getDetail(clientId, loginTime));
    }

    /** 会话上报时序（LOGIN→HEARTBEAT…→CLOSE/TIMEOUT，按 server_time 升序）。 */
    @GetMapping("/{clientId}/{loginTime}/timeline")
    public ApiResult<TimelineResult> timeline(
            @PathVariable String clientId,
            @PathVariable @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime loginTime,
            PageQuery pageQuery) {
        pageQuery.validate();
        return ApiResult.success(sessionQueryService.getTimeline(clientId, loginTime, pageQuery.page(), pageQuery.size()));
    }
}
