package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.exception.AccessDeniedException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 接口级权限校验入口：所有业务接口的「谁能做什么」都必须经过这里。
 *
 * <p>判定依据是 access_token 里的 permissions（由 IdP 按 用户-角色-权限 关联计算），
 * 不读角色名、不查用户目录，因此权限调整对资源服务零改动。
 *
 * <p>另有一层「调用端」约束：用户 / 角色 / 权限<b>管理接口</b>只允许管控端
 * （{@code security.auth.console-client-ids}）的 token 调用。桌面客户端没有管理员概念，
 * 即使被误授予管理权限，也只能通过 {@code /users/me} 查看自己、更新自己。
 * 注意这是「调用端准入」，与「权限点授权」是两个独立条件，不参与角色名判定。
 */
@Component
@RequiredArgsConstructor
public class AccessGuard {

    private final SecurityAuthProperties properties;

    /** 取当前身份并断言具备指定权限；缺失抛 40301。 */
    public OidcPrincipal require(String permission) {
        OidcPrincipal principal = AuthContext.require();
        if (!principal.hasPermission(permission)) {
            throw new AccessDeniedException("缺少权限：" + permission);
        }
        return principal;
    }

    /** 只取身份、不校验权限（用于「查自己 / 查别人」这类分支判断）。 */
    public OidcPrincipal current() {
        return AuthContext.require();
    }

    /** 当前调用方是否来自管控端 OIDC client。 */
    public boolean isConsoleClient() {
        return isConsoleClient(AuthContext.current());
    }

    public boolean isConsoleClient(OidcPrincipal principal) {
        return principal != null && properties.getConsoleClientIds().contains(principal.clientId());
    }

    /** 管理端接口统一入口：权限点 + 管控端来源，两者缺一不可。 */
    public OidcPrincipal requireConsole(String permission) {
        OidcPrincipal principal = require(permission);
        if (!isConsoleClient(principal)) {
            throw new AccessDeniedException("该接口仅允许管控端调用：" + permission);
        }
        return principal;
    }
}
