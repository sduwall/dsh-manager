package com.dsh.manager.service.workspace;

import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 工作台级授权判定（纯函数，便于单测）。
 *
 * <p>判定基于该工作台的授权行 {@link WorkspaceGrant}，不再读工作台表的 JSON 列。
 * 三类主体：全局角色（token roles）、用户 stable sub、工作台本地角色成员。
 * 两条独立规则：
 * <ul>
 *   <li><b>管理</b>：全局 {@code workspace:manage} 超级权限，或内置 {@code ADMIN} 角色；
 *       或管理角色/用户/本地角色命中当前身份。</li>
 *   <li><b>使用</b>：管理授权隐含使用；或使用角色/用户/本地角色命中当前身份。</li>
 * </ul>
 * 无任何授权行时普通用户既不能看也不能用；内置管理员不受此限制。
 */
public final class WorkspaceAcl {

    private WorkspaceAcl() {
    }

    /**
     * 是否具备可管理全部工作台的超级身份。
     *
     * <p>两个来源任一命中：全局 {@code workspace:manage} 权限点，或内置 {@code ADMIN} 角色。
     * 认 ADMIN 角色是为了不让「管理员＝全权限」依赖某个业务角色（{@code WORKSPACE_MANAGER}）
     * 的授权行：那层关联一旦被清理，管理员就会退化成按授权过滤，工作台列表变空。
     */
    public static boolean isSuperAdmin(OidcPrincipal principal) {
        return principal != null
                && (principal.hasPermission(Permission.WORKSPACE_MANAGE)
                || principal.hasRole(Permission.ROLE_ADMIN));
    }

    /** 兼容旧调用：不含工作台本地角色成员。 */
    public static boolean canManage(OidcPrincipal principal, Collection<WorkspaceGrant> grants) {
        return canManage(principal, grants, Set.of());
    }

    public static boolean canManage(OidcPrincipal principal, Collection<WorkspaceGrant> grants,
                                    Collection<String> workspaceRoleCodes) {
        if (principal == null) {
            return false;
        }
        if (isSuperAdmin(principal)) {
            return true;
        }
        return hits(grants, WorkspaceGrant.PERM_MANAGE, principal, workspaceRoleCodes);
    }

    /** 兼容旧调用：不含工作台本地角色成员。 */
    public static boolean canUse(OidcPrincipal principal, Collection<WorkspaceGrant> grants) {
        return canUse(principal, grants, Set.of());
    }

    public static boolean canUse(OidcPrincipal principal, Collection<WorkspaceGrant> grants,
                                 Collection<String> workspaceRoleCodes) {
        if (principal == null) {
            return false;
        }
        if (canManage(principal, grants, workspaceRoleCodes)) {
            return true;
        }
        return hits(grants, WorkspaceGrant.PERM_USE, principal, workspaceRoleCodes);
    }

    /** 授权行里是否有指定权限、且主体命中当前用户的全局角色、sub 或工作台本地角色。 */
    private static boolean hits(Collection<WorkspaceGrant> grants, String permission, OidcPrincipal principal,
                                Collection<String> workspaceRoleCodes) {
        if (grants == null || grants.isEmpty()) {
            return false;
        }
        String sub = principal.stableId();
        List<String> roles = principal.roles();
        Collection<String> localRoles = workspaceRoleCodes == null ? Set.of() : workspaceRoleCodes;
        for (WorkspaceGrant g : grants) {
            if (g == null || !permission.equals(g.getPermission()) || g.getPrincipalId() == null) {
                continue;
            }
            String type = g.getPrincipalType();
            if (WorkspaceGrant.TYPE_USER.equals(type)) {
                if (!sub.isBlank() && sub.equals(g.getPrincipalId())) {
                    return true;
                }
            } else if (WorkspaceGrant.TYPE_ROLE.equals(type) && roles.contains(g.getPrincipalId())) {
                return true;
            } else if (WorkspaceGrant.TYPE_WORKSPACE_ROLE.equals(type)
                    && localRoles.contains(g.getPrincipalId())) {
                return true;
            }
        }
        return false;
    }
}
