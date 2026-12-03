package com.dsh.manager.controller.system;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.annotation.ReadOnlyApi;
import com.dsh.manager.domain.vo.SystemStatusVO;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.system.SystemStatusService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 运行状态（只读）：数据库 / Redis / Centrifugo / JVM / 磁盘 / 审计队列。 */
@RestController
@RequestMapping("/api/v1/system")
@RequiredArgsConstructor
public class SystemStatusController {

    private final SystemStatusService statusService;
    private final AccessGuard accessGuard;

    @ReadOnlyApi
    @GetMapping("/status")
    public ApiResult<SystemStatusVO> status() {
        accessGuard.requireConsole(Permission.SYSTEM_STATUS_VIEW);
        return ApiResult.success(statusService.snapshot());
    }
}
