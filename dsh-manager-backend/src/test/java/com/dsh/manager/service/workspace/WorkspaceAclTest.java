package com.dsh.manager.service.workspace;

import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 工作台级授权：默认拒绝、管理隐含使用、角色/用户双维度、基于关系表授权行。 */
class WorkspaceAclTest {

    @Test
    void emptyGrantsAreInvisibleToNormalUser() {
        OidcPrincipal user = principal("u1", List.of("USER"), List.of());

        assertFalse(WorkspaceAcl.canManage(user, List.of()));
        assertFalse(WorkspaceAcl.canUse(user, List.of()));
    }

    @Test
    void globalWorkspaceManageIsSuperPermission() {
        OidcPrincipal admin = principal("admin", List.of("ADMIN"), List.of(Permission.WORKSPACE_MANAGE));

        assertTrue(WorkspaceAcl.canManage(admin, List.of()));
        assertTrue(WorkspaceAcl.canUse(admin, List.of()));
    }

    @Test
    void manageRoleImpliesUseButUseRoleDoesNotManage() {
        List<WorkspaceGrant> grants = List.of(
                grant(WorkspaceGrant.TYPE_ROLE, "WORKSPACE_MANAGER", WorkspaceGrant.PERM_MANAGE),
                grant(WorkspaceGrant.TYPE_ROLE, "USER", WorkspaceGrant.PERM_USE));
        OidcPrincipal manager = principal("m1", List.of("WORKSPACE_MANAGER"), List.of());
        OidcPrincipal plain = principal("u1", List.of("USER"), List.of());

        assertTrue(WorkspaceAcl.canManage(manager, grants));
        assertTrue(WorkspaceAcl.canUse(manager, grants));
        assertFalse(WorkspaceAcl.canManage(plain, grants));
        assertTrue(WorkspaceAcl.canUse(plain, grants));
    }

    @Test
    void userSubGrantsWorkIndependentlyOfRoles() {
        List<WorkspaceGrant> grants = List.of(
                grant(WorkspaceGrant.TYPE_USER, "admin-sub", WorkspaceGrant.PERM_MANAGE),
                grant(WorkspaceGrant.TYPE_USER, "use-sub", WorkspaceGrant.PERM_USE));
        OidcPrincipal manager = principal("admin-sub", List.of("USER"), List.of());
        OidcPrincipal user = principal("use-sub", List.of("OTHER"), List.of());
        OidcPrincipal stranger = principal("stranger", List.of("USER"), List.of());

        assertTrue(WorkspaceAcl.canManage(manager, grants));
        assertTrue(WorkspaceAcl.canUse(manager, grants));
        assertFalse(WorkspaceAcl.canManage(user, grants));
        assertTrue(WorkspaceAcl.canUse(user, grants));
        assertFalse(WorkspaceAcl.canUse(stranger, grants));
    }

    @Test
    void blankSubNeverMatches() {
        List<WorkspaceGrant> grants = List.of(
                grant(WorkspaceGrant.TYPE_USER, " ", WorkspaceGrant.PERM_USE));
        OidcPrincipal blank = principal("  ", List.of(), List.of());

        assertFalse(WorkspaceAcl.canUse(blank, grants));
    }

    @Test
    void nullEntriesAreSkipped() {
        List<WorkspaceGrant> grants = java.util.Arrays.asList(
                null,
                grant(WorkspaceGrant.TYPE_USER, null, WorkspaceGrant.PERM_USE),
                grant(WorkspaceGrant.TYPE_USER, "u1", WorkspaceGrant.PERM_USE));
        OidcPrincipal user = principal("u1", List.of(), List.of());

        assertTrue(WorkspaceAcl.canUse(user, grants));
    }

    private WorkspaceGrant grant(String type, String principalId, String permission) {
        WorkspaceGrant g = new WorkspaceGrant();
        g.setPrincipalType(type);
        g.setPrincipalId(principalId);
        g.setPermission(permission);
        return g;
    }

    private OidcPrincipal principal(String sub, List<String> roles, List<String> permissions) {
        return new OidcPrincipal(sub, sub, sub, "", "console", "", 0L, roles, permissions);
    }
}
