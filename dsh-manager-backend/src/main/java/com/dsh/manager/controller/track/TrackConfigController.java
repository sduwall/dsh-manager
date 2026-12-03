package com.dsh.manager.controller.track;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.TrackConfigSaveRequest;
import com.dsh.manager.domain.entity.TrackConfig;
import com.dsh.manager.service.track.TrackConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import com.dsh.manager.common.annotation.ReadOnlyApi;

/**
 * 埋点配置后台管理（浏览器页面可视化维护事件开关/采样率/维度白名单）。
 */
@RestController
@RequestMapping("/api/v1/admin/track-config")
@RequiredArgsConstructor
public class TrackConfigController {

    private final TrackConfigService trackConfigService;

    /** 配置列表（可按 appId 过滤）。 */
    @ReadOnlyApi
    @PostMapping("/list")
    public ApiResult<List<TrackConfig>> list(@RequestParam(value = "appId", required = false) String appId) {
        return ApiResult.success(trackConfigService.listAll(appId));
    }

    /** 新增配置。 */
    @PostMapping("/create")
    public ApiResult<TrackConfig> create(@Valid @RequestBody TrackConfigSaveRequest request) {
        return ApiResult.success(trackConfigService.create(request));
    }

    /** 编辑配置。 */
    @PostMapping("/update/{id}")
    public ApiResult<TrackConfig> update(@PathVariable Long id, @Valid @RequestBody TrackConfigSaveRequest request) {
        return ApiResult.success(trackConfigService.update(id, request));
    }

    /** 删除配置。 */
    @PostMapping("/delete/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        trackConfigService.delete(id);
        return ApiResult.success();
    }

    /** 手动清空拉取缓存。 */
    @PostMapping("/refresh")
    public ApiResult<Void> refresh() {
        trackConfigService.refresh();
        return ApiResult.success();
    }
}
