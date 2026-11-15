package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.exception.AccessDeniedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 校验入口：缺权限一律 40301，不会因为角色叫 ADMIN 就放行；管理接口还额外要求管控端来源。 */
class AccessGuardTest {

    private static final String CONSOLE = "dsh-manager-console";
    private static final String DESKTOP = "wall-harness-desk";

    private final SecurityAuthProperties properties = new SecurityAuthProperties();
    private final AccessGuard guard = new AccessGuard(properties);

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void loginAs(String clientId, List<String> roles, List<String> permissions) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        OidcPrincipal principal = new OidcPrincipal("u-1", "alice", "Alice", "a@example.com",
                clientId, "openid", System.currentTimeMillis() / 1000L + 3600L,
                roles, permissions);
        AuthContext.set(request, principal);
    }

    private void loginAs(List<String> roles, List<String> permissions) {
        loginAs(CONSOLE, roles, permissions);
    }

    @Test
    void passesWhenPermissionPresent() {
        loginAs(List.of(Permission.ROLE_USER), List.of(Permission.USER_LIST));
        assertSame(AuthContext.current(), guard.require(Permission.USER_LIST));
        assertTrue(guard.isConsoleClient());
    }

    @Test
    void rejectsAdminRoleWithoutPermission() {
        loginAs(List.of(Permission.ROLE_ADMIN), List.of());
        assertThrows(AccessDeniedException.class, () -> guard.require(Permission.USER_DELETE));
    }

    @Test
    void rejectsEmptyPermissionSet() {
        loginAs(List.of(), List.of());
        assertThrows(AccessDeniedException.class, () -> guard.require(Permission.USER_READ_SELF));
    }

    /** 桌面客户端即便拿到全部管理权限，也不能调用管理接口（客户端没有管理员概念）。 */
    @Test
    void desktopClientCannotUseManagementPermissions() {
        loginAs(DESKTOP, List.of(Permission.ROLE_ADMIN),
                List.of(Permission.USER_LIST, Permission.USER_DELETE, Permission.ROLE_MANAGE));
        assertFalse(guard.isConsoleClient());
        // 普通权限点仍可用于「查看自己 / 更新自己」
        assertThrows(AccessDeniedException.class, () -> guard.requireConsole(Permission.USER_LIST));
        assertThrows(AccessDeniedException.class, () -> guard.requireConsole(Permission.USER_DELETE));
        assertThrows(AccessDeniedException.class, () -> guard.requireConsole(Permission.ROLE_MANAGE));
    }

    /** 管控端来源清单本身可配置：新增管控端 client 无需改代码。 */
    @Test
    void consoleClientListIsConfigurable() {
        properties.setConsoleClientIds(List.of("my-new-console"));
        loginAs("my-new-console", List.of(), List.of(Permission.USER_LIST));
        assertTrue(guard.isConsoleClient());
        assertSame(AuthContext.current(), guard.requireConsole(Permission.USER_LIST));
    }
}
