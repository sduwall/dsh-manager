package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.CapabilityInstallUpload;
import com.dsh.manager.domain.dto.CapabilityInvokeUpload;
import com.dsh.manager.domain.dto.CapabilityUsageUpload;
import com.dsh.manager.service.auth.IdentityOverride;
import com.dsh.manager.service.capability.CapabilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 【插件与技能分析】客户端上传接口。
 *
 * <p>路径前缀 {@code /api/v1/capability/upload}，统一响应体 {@code {code,message,data}}，
 * 鉴权沿用既有 Bearer Token（AuthFilter 已覆盖 {@code /api/v1/capability/} 前缀）。
 *
 * <p>三类上报：
 * <ol>
 *   <li>{@code /install} — 每次安装/卸载上报一条（含插件/技能类型、成功/失败、客户端/租户信息）</li>
 *   <li>{@code /used}    — 上报当前客户端装了/在用的 plugin·skill 清单</li>
 *   <li>{@code /called}  — 上报当前客户端正在调用的 plugin·skill 清单</li>
 * </ol>
 */
@RestController
@RequestMapping("/api/v1/capability/upload")
@RequiredArgsConstructor
public class CapabilityUploadController {

    private final CapabilityService capabilityService;

    /** 安装/卸载事件上报。 */
    @PostMapping("/install")
    public ApiResult<Void> install(@RequestBody CapabilityInstallUpload dto) {
        IdentityOverride.apply(dto, CapabilityInstallUpload::setUserId, CapabilityInstallUpload::setUserName);
        return capabilityService.uploadInstall(dto);
    }

    /** 调用事件上报。 */
    @PostMapping("/invoke")
    public ApiResult<Void> invoke(@RequestBody CapabilityInvokeUpload dto) {
        IdentityOverride.apply(dto, CapabilityInvokeUpload::setUserId, CapabilityInvokeUpload::setUserName);
        return capabilityService.uploadInvoke(dto);
    }

    /** 当前客户端「在用」快照上报。 */
    @PostMapping("/used")
    public ApiResult<Void> used(@RequestBody CapabilityUsageUpload dto) {
        IdentityOverride.apply(dto, CapabilityUsageUpload::setUserId, CapabilityUsageUpload::setUserName);
        return capabilityService.uploadUsage(dto, false);
    }

    /** 当前客户端「调用中」快照上报。 */
    @PostMapping("/called")
    public ApiResult<Void> called(@RequestBody CapabilityUsageUpload dto) {
        IdentityOverride.apply(dto, CapabilityUsageUpload::setUserId, CapabilityUsageUpload::setUserName);
        return capabilityService.uploadUsage(dto, true);
    }
}
