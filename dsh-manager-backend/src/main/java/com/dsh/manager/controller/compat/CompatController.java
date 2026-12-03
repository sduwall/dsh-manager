package com.dsh.manager.controller.compat;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.CompatCheckRequest;
import com.dsh.manager.domain.vo.CompatCheckVO;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.compat.CompatService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.dsh.manager.common.annotation.ReadOnlyApi;

/**
 * 兼容性预检接口（管控端 + 客户端共用）。
 *
 * <p>纯计算、不落库：把工作台/配方的适用版本区间与各插件/技能要求的区间做交集判定，
 * 让「配置时」就能看到冲突，而不是等 dsh 安装时才失败。
 */
@RestController
@RequestMapping("/api/v1/compat")
@RequiredArgsConstructor
public class CompatController {

    private final CompatService compatService;

    @ReadOnlyApi
    @PostMapping("/check")
    public ApiResult<CompatCheckVO> check(@RequestBody CompatCheckRequest req) {
        AuthContext.require();
        return ApiResult.success(compatService.check(req));
    }
}
