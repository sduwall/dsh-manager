package com.dsh.manager.service.recipe;

import com.dsh.manager.domain.entity.RecipeGrant;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 配方授权判定：全局超权、配方授权行、profile 继承三条来源的正交组合。
 */
class RecipeAclTest {

    private static final String PROFILE = "wall-web";

    @Test
    void globalManageCoversManageAndUse() {
        OidcPrincipal admin = principal(List.of("ADMIN"), List.of());
        assertTrue(RecipeAcl.canManage(admin, List.of(), ProfileAccess.none(), PROFILE));
        assertTrue(RecipeAcl.canUse(admin, List.of(), ProfileAccess.none(), PROFILE));
    }

    @Test
    void recipeUsePermissionOnlyGrantsUse() {
        OidcPrincipal user = principal(List.of("USER"), List.of(Permission.RECIPE_USE));
        assertFalse(RecipeAcl.canManage(user, List.of(), ProfileAccess.none(), PROFILE));
        assertTrue(RecipeAcl.canUse(user, List.of(), ProfileAccess.none(), PROFILE));
    }

    @Test
    void grantRowHitsByRoleOrSub() {
        RecipeGrant byRole = grant(RecipeGrant.TYPE_ROLE, "OPS", RecipeGrant.PERM_MANAGE);
        RecipeGrant bySub = grant(RecipeGrant.TYPE_USER, "u-wall", RecipeGrant.PERM_USE);

        OidcPrincipal ops = principal(List.of("OPS"), List.of());
        OidcPrincipal wall = principal(List.of("USER"), List.of());

        assertTrue(RecipeAcl.canManage(ops, List.of(byRole), ProfileAccess.none(), PROFILE));
        assertTrue(RecipeAcl.canUse(ops, List.of(byRole), ProfileAccess.none(), PROFILE), "管理隐含使用");
        assertFalse(RecipeAcl.canManage(wall, List.of(bySub), ProfileAccess.none(), PROFILE));
        assertTrue(RecipeAcl.canUse(wall, List.of(bySub), ProfileAccess.none(), PROFILE));
    }

    @Test
    void unrelatedPrincipalGetsNothing() {
        RecipeGrant other = grant(RecipeGrant.TYPE_USER, "u-other", RecipeGrant.PERM_MANAGE);
        OidcPrincipal wall = principal(List.of("USER"), List.of());

        assertFalse(RecipeAcl.canManage(wall, List.of(other), ProfileAccess.none(), PROFILE));
        assertFalse(RecipeAcl.canUse(wall, List.of(other), ProfileAccess.none(), PROFILE));
    }

    @Test
    void profileInheritanceCoversManageAndUse() {
        ProfileAccess manage = ProfileAccess.of(false, false, Set.of(PROFILE), Set.of(PROFILE));
        ProfileAccess use = ProfileAccess.of(false, false, Set.of(), Set.of(PROFILE));

        OidcPrincipal user = principal(List.of("USER"), List.of());
        assertTrue(RecipeAcl.canManage(user, List.of(), manage, PROFILE));
        assertFalse(RecipeAcl.canManage(user, List.of(), use, PROFILE));
        assertTrue(RecipeAcl.canUse(user, List.of(), use, PROFILE));
        // 键不匹配的 profile 不继承
        assertFalse(RecipeAcl.canUse(user, List.of(), use, "wall-agent-team"));
    }

    @Test
    void nullPrincipalIsDenied() {
        assertFalse(RecipeAcl.canManage(null, List.of(), ProfileAccess.none(), PROFILE));
        assertFalse(RecipeAcl.canUse(null, List.of(), ProfileAccess.none(), PROFILE));
    }

    private static OidcPrincipal principal(List<String> roles, List<String> permissions) {
        return new OidcPrincipal("u-wall", "wall", "Wall", "", "desk", "", 0L, roles, permissions);
    }

    private static RecipeGrant grant(String type, String principalId, String permission) {
        RecipeGrant g = new RecipeGrant();
        g.setRecipeId(1L);
        g.setPrincipalType(type);
        g.setPrincipalId(principalId);
        g.setPermission(permission);
        return g;
    }
}
