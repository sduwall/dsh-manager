package com.dsh.manager.controller.ratelimit;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.RateLimitSettingSaveRequest;
import com.dsh.manager.domain.entity.GlobalRateLimitSetting;
import com.dsh.manager.service.ratelimit.ApiRateLimitSettingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.dsh.manager.common.annotation.ReadOnlyApi;

/**
 * 限流兜底设置管理接口（管理端）。
 *
 * <p>兜底类型(fallback)与集群机器数(node-count)由此实时修改并落库，集群各实例即时感知，
 * 无需重启；默认无任何规则 = 全局不限流。
 */
@RestController
@RequestMapping("/api/v1/admin/rate-limit/setting")
@RequiredArgsConstructor
public class ApiRateLimitSettingController {

    private final ApiRateLimitSettingService service;

    /** 当前兜底设置。 */
    @ReadOnlyApi
    @PostMapping("/get")
    public ApiResult<GlobalRateLimitSetting> get() {
        return ApiResult.success(service.get());
    }

    /** 保存兜底设置（即时刷新集群缓存）。 */
    @PostMapping("/save")
    public ApiResult<GlobalRateLimitSetting> save(@Valid @RequestBody RateLimitSettingSaveRequest req) {
        return ApiResult.success(service.save(req));
    }
}
