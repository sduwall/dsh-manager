package com.dsh.manager.controller.user;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.UserRegisterRequest;
import com.dsh.manager.domain.vo.UserVO;
import com.dsh.manager.service.user.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 匿名自助注册端点。
 *
 * <p>AuthFilter 已改为「默认拒绝」，本路径由配置
 * {@code security.auth.permit-all-paths} 显式豁免（增减豁免项只改配置，不改代码）。
 * 已登录调用方若被收回 user:register 权限，则同样会被拒绝（见 UserService#register）。
 * 防刷复用全局 ApiRateLimitInterceptor（对 /api/** 生效），规则由 tbl_api_rate_limit_rule 配置。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class RegisterController {

    private final UserService userService;

    @PostMapping("/register")
    public ApiResult<UserVO> register(@Valid @RequestBody UserRegisterRequest req) {
        return ApiResult.success(userService.register(req));
    }
}
