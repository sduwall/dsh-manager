package com.dsh.manager.controller.client;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.annotation.ReadOnlyApi;
import com.dsh.manager.domain.vo.UiPolicyVO;
import com.dsh.manager.service.client.UiPolicyService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 客户端界面策略：分页档位 / 默认档 / 上限。
 *
 * <p>挂在 {@code /api/v1/client/} 前缀下，沿用 AuthFilter 的 OIDC Token 鉴权（客户端只带
 * Bearer，不需要管控端权限点）；只读接口不进审计，避免每次开面板都写一条审计。
 */
@RestController
@RequestMapping("/api/v1/client/ui-policy")
@RequiredArgsConstructor
public class UiPolicyController {

    private final UiPolicyService uiPolicyService;

    /** 当前生效的分页口径，来自管控端「通用配置 · 每页候选行数 / 最大每页条数」。 */
    @ReadOnlyApi
    @GetMapping
    public ApiResult<UiPolicyVO> current() {
        return ApiResult.success(uiPolicyService.current());
    }
}
