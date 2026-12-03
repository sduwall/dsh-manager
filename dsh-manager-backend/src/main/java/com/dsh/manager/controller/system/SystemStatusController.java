package com.dsh.manager.controller.system;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.annotation.ReadOnlyApi;
import com.dsh.manager.domain.vo.InstanceOverviewVO;
import com.dsh.manager.domain.vo.SystemStatusVO;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.system.InstanceRegistryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运行状态（只读）。
 *
 * <p>三个口径要分清，否则多实例部署下一定会误读：
 * <ul>
 *   <li>{@code /instances}：全部实例的聚合视图，页面首屏用这个；</li>
 *   <li>{@code /instances/{id}}：某台实例的体检明细（离线实例给最后一帧快照）；</li>
 *   <li>{@code /status}：当前处理本次请求的实例的实时快照，保留给排障与旧调用方。</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/system")
@RequiredArgsConstructor
public class SystemStatusController {

    private final InstanceRegistryService registryService;
    private final AccessGuard accessGuard;

    @ReadOnlyApi
    @GetMapping("/instances")
    public ApiResult<InstanceOverviewVO> instances() {
        accessGuard.requireConsole(Permission.SYSTEM_STATUS_VIEW);
        return ApiResult.success(registryService.overview());
    }

    @ReadOnlyApi
    @GetMapping("/instances/{instanceId}")
    public ApiResult<SystemStatusVO> instance(@PathVariable String instanceId) {
        accessGuard.requireConsole(Permission.SYSTEM_STATUS_VIEW);
        return ApiResult.success(registryService.detail(instanceId));
    }

    @ReadOnlyApi
    @GetMapping("/status")
    public ApiResult<SystemStatusVO> status() {
        accessGuard.requireConsole(Permission.SYSTEM_STATUS_VIEW);
        return ApiResult.success(registryService.localSnapshot());
    }
}
