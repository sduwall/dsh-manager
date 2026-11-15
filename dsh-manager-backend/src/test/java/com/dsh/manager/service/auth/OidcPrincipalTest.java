package com.dsh.manager.service.auth;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** RBAC 核心约束：角色名本身不授予任何权限，判定只看 permissions 集合。 */
class OidcPrincipalTest {

    private static OidcPrincipal principal(List<String> roles, List<String> permissions) {
        return new OidcPrincipal("u-1", "alice", "Alice", "a@example.com",
                "dsh-manager-console", "openid", System.currentTimeMillis() / 1000L + 3600L,
                roles, permissions);
    }

    @Test
    void ordinaryRoleCanBeGrantedAdminPermission() {
        OidcPrincipal p = principal(List.of(Permission.ROLE_USER),
                List.of(Permission.USER_DELETE, Permission.USER_LIST));
        assertFalse(p.hasRole(Permission.ROLE_ADMIN));
        assertTrue(p.hasPermission(Permission.USER_DELETE));
        assertTrue(p.hasPermission(Permission.USER_LIST));
        assertFalse(p.hasPermission(Permission.ROLE_MANAGE));
    }

    @Test
    void adminRoleWithoutPermissionIsNotAuthorized() {
        OidcPrincipal p = principal(List.of(Permission.ROLE_ADMIN), List.of());
        assertTrue(p.hasRole(Permission.ROLE_ADMIN));
        assertFalse(p.hasPermission(Permission.USER_DELETE));
        assertFalse(p.hasPermission(Permission.USER_LIST));
    }

    @Test
    void legacyConstructorDefaultsToNoPermissions() {
        OidcPrincipal p = new OidcPrincipal("u-1", "alice", "Alice", "a@example.com",
                "dsh-manager-console", "openid", System.currentTimeMillis() / 1000L + 3600L);
        assertTrue(p.roles().isEmpty());
        assertTrue(p.permissions().isEmpty());
        assertFalse(p.hasPermission(Permission.USER_READ_SELF));
    }
}
