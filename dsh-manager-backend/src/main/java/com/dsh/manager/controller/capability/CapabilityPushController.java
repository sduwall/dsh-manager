package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.vo.CapabilityPushTokenVO;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.push.CentrifugoService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 客户端实时通道凭证接口。
 *
 * <p>路径刻意落在 {@code /api/v1/capability} 前缀内：桌面端 Rust 的
 * {@code cloud_capability_get} 只放行该前缀，无需为推送新增命令或放宽白名单。
 * 接口本身受 AuthFilter 保护（OIDC access_token），只签发「订阅目录频道」的短期 JWT。
 */
@RestController
@RequestMapping("/api/v1/capability/push")
@RequiredArgsConstructor
public class CapabilityPushController {

    private final CentrifugoService centrifugoService;

    @GetMapping("/token")
    public ApiResult<CapabilityPushTokenVO> token(
            @RequestParam(required = false) String clientName,
            @RequestParam(required = false) String clientVersion,
            @RequestParam(required = false) String clientIp,
            @RequestParam(required = false) String clientMac,
            @RequestParam(required = false) String clientProfile,
            @RequestParam(required = false) String clientWorkspace,
            @RequestParam(required = false) String clientId) {
        var principal = AuthContext.current();
        String subject = principal == null ? "" : principal.stableId();
        // 展示名走统一入口：displayName → username → sub，与审计字段口径一致。
        String userName = principal == null ? "" : principal.operatorName();
        // 客户端自报 IP/MAC/profile/workspace/clientId 仅用于运维识别与通知路由，
        // 不受信任（不参与任何鉴权），故原样透传。
        return ApiResult.success(centrifugoService.issueToken(
                subject, userName, clientName, clientVersion, clientIp, clientMac,
                clientProfile, clientWorkspace, clientId));
    }
}
