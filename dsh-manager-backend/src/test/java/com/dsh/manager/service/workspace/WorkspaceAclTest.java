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
    void builtInAdminRoleIsSuperAdminWithoutPermissionPoint() {
        // 不挂 WORKSPACE_MANAGER 业务角色、也不带 workspace:manage 权限点，仅 ADMIN 角色
        OidcPrincipal admin = principal("admin", List.of(Permission.ROLE_ADMIN), List.of());

        assertTrue(WorkspaceAcl.isSuperAdmin(admin));
        assertTrue(WorkspaceAcl.canManage(admin, List.of()));
        assertTrue(WorkspaceAcl.canUse(admin, List.of()));
        // 即使授权行是 null 或空，管理员也不受影响
        assertTrue(WorkspaceAcl.canManage(admin, null));
    }

    @Test
    void adminSuperIdentityDoesNotLeakToOtherPrincipals() {
        OidcPrincipal user = principal("u1", List.of("WORKSPACE_MANAGER"), List.of());

        assertFalse(WorkspaceAcl.isSuperAdmin(user));
        assertFalse(WorkspaceAcl.canManage(user, List.of()));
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
    void workspaceRoleGrantNeedsLocalRoleMembership() {
        List<WorkspaceGrant> grants = List.of(
                grant(WorkspaceGrant.TYPE_WORKSPACE_ROLE, "REVIEWER", WorkspaceGrant.PERM_USE),
                grant(WorkspaceGrant.TYPE_WORKSPACE_ROLE, "MANAGER", WorkspaceGrant.PERM_MANAGE));
        OidcPrincipal member = principal("u1", List.of("USER"), List.of());

        assertFalse(WorkspaceAcl.canUse(member, grants));
        assertTrue(WorkspaceAcl.canUse(member, grants, List.of("REVIEWER")));
        assertFalse(WorkspaceAcl.canManage(member, grants, List.of("REVIEWER")));
        assertTrue(WorkspaceAcl.canManage(member, grants, List.of("MANAGER")));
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

    /**
     * 继承是单向的：配方权限（recipe:use / recipe:manage）不得外溢成工作台权限。
     *
     * <p>只读 {@code tbl_workspace_grant}：没命中任何工作台授权行时，即便名下有配方权限，
     * 也既不能用也不能管理该工作台。
     */
    @Test
    void recipePermissionDoesNotGrantWorkspaceAccess() {
        List<WorkspaceGrant> otherUserGrants = List.of(
                grant(WorkspaceGrant.TYPE_USER, "u2", WorkspaceGrant.PERM_MANAGE));

        for (String recipePermission : List.of("recipe:use", "recipe:manage")) {
            OidcPrincipal recipeUser = principal("u1", List.of("USER"), List.of(recipePermission));

            assertFalse(WorkspaceAcl.canUse(recipeUser, List.of()),
                    recipePermission + " 不应等价于工作台使用权");
            assertFalse(WorkspaceAcl.canManage(recipeUser, List.of()),
                    recipePermission + " 不应等价于工作台管理权");
            assertFalse(WorkspaceAcl.canUse(recipeUser, otherUserGrants));
            assertFalse(WorkspaceAcl.canManage(recipeUser, otherUserGrants));
        }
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
