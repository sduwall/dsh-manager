package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.vo.CapabilityPushTokenVO;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.push.CentrifugoService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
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
    public ApiResult<CapabilityPushTokenVO> token() {
        String subject = AuthContext.current() == null ? "" : AuthContext.current().stableId();
        return ApiResult.success(centrifugoService.issueToken(subject));
    }
}
