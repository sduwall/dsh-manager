package com.dsh.manager.service.recipe;

import com.dsh.manager.domain.entity.RecipeGrant;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;

import java.util.Collection;
import java.util.List;

/**
 * 配方级授权判定（纯函数，便于单测）。
 *
 * <p>三条来源，任一命中即可：
 * <ol>
 *   <li><b>全局超权</b>：{@code recipe:manage}（管理）/ {@code recipe:use}（使用）/ 内置 {@code ADMIN} 角色；</li>
 *   <li><b>配方授权行</b>：{@code tbl_recipe_grant} 里 MANAGE / USE 命中当前角色或用户 sub；</li>
 *   <li><b>profile 继承（单向）</b>：当前用户对该配方「建议 profile」下任一工作台有管理 / 使用权
 *       （见 {@link ProfileAccessResolver}）——管理授权隐含使用。
 *       <b>反向不成立</b>：配方授权不会让人获得该 profile 下任何工作台的权限，
 *       配方只决定「能装哪些包、能维护哪条配方」，工作台的准入仍只看 {@code tbl_workspace_grant}。</li>
 * </ol>
 *
 * <p>默认拒绝：以上都不命中时，普通用户在客户端与管控端都看不到该配方。
 * 认 ADMIN 角色与工作台口径一致：不让「管理员＝全权限」依赖某个业务角色的授权行，
 * 否则那层关联被清理后管理员会退化成空列表。
 */
public final class RecipeAcl {

    private RecipeAcl() {
    }

    /** 可维护全部配方：全局 {@code recipe:manage} 或内置 ADMIN 角色。 */
    public static boolean isGlobalManage(OidcPrincipal principal) {
        return principal != null
                && (principal.hasPermission(Permission.RECIPE_MANAGE)
                || principal.hasRole(Permission.ROLE_ADMIN));
    }

    /** 可使用全部配方：管理超权，或全局 {@code recipe:use}。 */
    public static boolean isGlobalUse(OidcPrincipal principal) {
        return isGlobalManage(principal)
                || (principal != null && principal.hasPermission(Permission.RECIPE_USE));
    }

    /** 是否可维护该配方（管理隐含使用）。 */
    public static boolean canManage(OidcPrincipal principal, Collection<RecipeGrant> grants,
                                    ProfileAccess profileAccess, String suggestedProfile) {
        if (principal == null) {
            return false;
        }
        if (isGlobalManage(principal)) {
            return true;
        }
        if (profileAccess != null && profileAccess.canManage(suggestedProfile)) {
            return true;
        }
        return hits(grants, RecipeGrant.PERM_MANAGE, principal);
    }

    /** 是否可使用该配方。 */
    public static boolean canUse(OidcPrincipal principal, Collection<RecipeGrant> grants,
                                 ProfileAccess profileAccess, String suggestedProfile) {
        if (principal == null) {
            return false;
        }
        if (isGlobalUse(principal)) {
            return true;
        }
        if (canManage(principal, grants, profileAccess, suggestedProfile)) {
            return true;
        }
        if (profileAccess != null && profileAccess.canUse(suggestedProfile)) {
            return true;
        }
        return hits(grants, RecipeGrant.PERM_USE, principal);
    }

    /** 授权行里是否有指定权限、且主体命中当前用户的全局角色或 stable sub。 */
    private static boolean hits(Collection<RecipeGrant> grants, String permission, OidcPrincipal principal) {
        if (grants == null || grants.isEmpty()) {
            return false;
        }
        String sub = principal.stableId();
        List<String> roles = principal.roles();
        for (RecipeGrant g : grants) {
            if (g == null || !permission.equals(g.getPermission()) || g.getPrincipalId() == null) {
                continue;
            }
            String type = g.getPrincipalType();
            if (RecipeGrant.TYPE_USER.equals(type)) {
                if (!sub.isBlank() && sub.equals(g.getPrincipalId())) {
                    return true;
                }
            } else if (RecipeGrant.TYPE_ROLE.equals(type) && roles.contains(g.getPrincipalId())) {
                return true;
            }
        }
        return false;
    }
}
