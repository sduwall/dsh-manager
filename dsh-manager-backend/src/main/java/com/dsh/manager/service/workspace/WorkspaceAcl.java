package com.dsh.manager.service.workspace;

import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;

import java.util.Collection;
import java.util.List;

/**
 * 工作台级授权判定（纯函数，便于单测）。
 *
 * <p>判定基于该工作台的授权行 {@link WorkspaceGrant}，不再读工作台表的 JSON 列。
 * 两条独立规则：
 * <ul>
 *   <li><b>管理</b>：全局 {@code workspace:manage} 超级权限；或管理角色/用户命中当前身份。</li>
 *   <li><b>使用</b>：管理授权隐含使用；或使用角色/用户命中当前身份。</li>
 * </ul>
 * 无任何授权行时普通用户既不能看也不能用；全局管理员不受此限制。
 */
public final class WorkspaceAcl {

    private WorkspaceAcl() {
    }

    /** 是否具备可管理全部工作台的全局超级权限。 */
    public static boolean isSuperAdmin(OidcPrincipal principal) {
        return principal != null && principal.hasPermission(Permission.WORKSPACE_MANAGE);
    }

    public static boolean canManage(OidcPrincipal principal, Collection<WorkspaceGrant> grants) {
        if (principal == null) {
            return false;
        }
        if (isSuperAdmin(principal)) {
            return true;
        }
        return hits(grants, WorkspaceGrant.PERM_MANAGE, principal);
    }

    public static boolean canUse(OidcPrincipal principal, Collection<WorkspaceGrant> grants) {
        if (principal == null) {
            return false;
        }
        if (canManage(principal, grants)) {
            return true;
        }
        return hits(grants, WorkspaceGrant.PERM_USE, principal);
    }

    /** 授权行里是否有指定权限、且主体命中当前用户的角色或 stable sub。 */
    private static boolean hits(Collection<WorkspaceGrant> grants, String permission, OidcPrincipal principal) {
        if (grants == null || grants.isEmpty()) {
            return false;
        }
        String sub = principal.stableId();
        List<String> roles = principal.roles();
        for (WorkspaceGrant g : grants) {
            if (g == null || !permission.equals(g.getPermission()) || g.getPrincipalId() == null) {
                continue;
            }
            if (WorkspaceGrant.TYPE_USER.equals(g.getPrincipalType())) {
                if (!sub.isBlank() && sub.equals(g.getPrincipalId())) {
                    return true;
                }
            } else if (WorkspaceGrant.TYPE_ROLE.equals(g.getPrincipalType())
                    && roles.contains(g.getPrincipalId())) {
                return true;
            }
        }
        return false;
    }
}
