package com.dsh.manager.controller.auth;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.domain.dto.LoginRequest;
import com.dsh.manager.domain.dto.LoginResponse;
import com.dsh.manager.domain.enums.AuthMode;
import com.dsh.manager.exception.AuthException;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管控台登录接口。
 *
 * <p>校验用户名/密码（写死 {@code security.auth.username/password}，默认 admin/Admin2026），
 * 成功返回后续请求使用的 API Key（取 {@code api-keys} 映射首项）。
 * 本接口不在 {@code /api/v1/client/**} 保护范围内。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final SecurityAuthProperties authProperties;

    /**
     * 登录：用户名 + 密码 → 返回 API Key。
     */
    @PostMapping("/login")
    public ApiResult<LoginResponse> login(@RequestBody LoginRequest req) {
        if (req == null || !authProperties.getUsername().equals(req.getUsername())
                || !authProperties.getPassword().equals(req.getPassword())) {
            throw new AuthException("用户名或密码错误");
        }
        String apiKey = authProperties.getApiKeys() == null ? null
                : authProperties.getApiKeys().keySet().stream().findFirst().orElse(null);
        if (apiKey == null) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "未配置 API Key 映射，无法登录");
        }
        log.info("[Auth] 管控台登录成功: {}", req.getUsername());
        return ApiResult.success(new LoginResponse(AuthMode.API_KEY.name(), apiKey));
    }
}
