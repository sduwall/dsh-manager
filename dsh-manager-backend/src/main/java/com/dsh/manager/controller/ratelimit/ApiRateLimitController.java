package com.dsh.manager.controller.ratelimit;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.ApiRateLimitRuleSaveRequest;
import com.dsh.manager.domain.entity.ApiRateLimitRule;
import com.dsh.manager.service.ratelimit.ApiRateLimitRuleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import com.dsh.manager.common.annotation.ReadOnlyApi;

/**
 * 限流规则管理接口（管理端）。
 *
 * <p>所有写操作（create/update/delete/refresh）均会即时刷新集群缓存，
 * 规则变更无需重启服务即生效。
 */
@RestController
@RequestMapping("/api/v1/admin/rate-limit")
@RequiredArgsConstructor
public class ApiRateLimitController {

    private final ApiRateLimitRuleService service;

    /** 规则列表（含停用）。 */
    @ReadOnlyApi
    @PostMapping("/list")
    public ApiResult<List<ApiRateLimitRule>> list() {
        return ApiResult.success(service.listAll());
    }

    /** 新增规则。 */
    @PostMapping("/create")
    public ApiResult<ApiRateLimitRule> create(@Valid @RequestBody ApiRateLimitRuleSaveRequest req) {
        return ApiResult.success(service.create(req));
    }

    /** 编辑规则。 */
    @PostMapping("/update/{id}")
    public ApiResult<ApiRateLimitRule> update(@PathVariable Long id,
                                              @Valid @RequestBody ApiRateLimitRuleSaveRequest req) {
        return ApiResult.success(service.update(id, req));
    }

    /** 删除规则。 */
    @PostMapping("/delete/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResult.success();
    }

    /** 手动刷新集群缓存。 */
    @PostMapping("/refresh")
    public ApiResult<Void> refresh() {
        service.refresh();
        return ApiResult.success();
    }
}
