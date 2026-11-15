package com.dsh.manager.service.auth;

import java.util.List;

/**
 * 从标准 OIDC access_token 解析出的调用方身份（不依赖任何私有用户目录）。
 *
 * <p>授权判定只依赖 {@link #permissions}（IdP 签发的有效权限点集合），
 * 不硬编码「ADMIN 角色」：角色只是权限的分组方式，可由管理员在 IdP 侧调整。
 *
 * @param sub              IdP 中的稳定用户标识，写入审计/上传/下载记录
 * @param username         {@code preferred_username}
 * @param displayName      {@code name}，为空时回退 username
 * @param email            {@code email}，可为空
 * @param clientId         发起授权的 OIDC 客户端（SPA / 桌面端）
 * @param scope            access_token 的 scope
 * @param expiresAt        exp（epoch 秒）
 * @param roles            用户持有的角色编码，仅用于展示
 * @param permissions      用户持有的有效权限点，鉴权的唯一依据
 */
public record OidcPrincipal(String sub, String username, String displayName, String email,
                            String clientId, String scope, long expiresAt,
                            List<String> roles, List<String> permissions) {

    /** 兼容未携带 RBAC claim 的旧 token 与既有单元测试。 */
    public OidcPrincipal(String sub, String username, String displayName, String email,
                         String clientId, String scope, long expiresAt) {
        this(sub, username, displayName, email, clientId, scope, expiresAt, List.of(), List.of());
    }

    public OidcPrincipal {
        roles = roles == null ? List.of() : List.copyOf(roles);
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }

    /** 是否具备指定权限点（RBAC 判定的唯一入口）。 */
    public boolean hasPermission(String permissionCode) {
        return permissionCode != null && permissions.contains(permissionCode);
    }

    public boolean hasRole(String roleCode) {
        return roleCode != null && roles.contains(roleCode);
    }

    /** 用于「操作人」展示：优先显示名，其次用户名，最后 sub。 */
    public String operatorName() {
        if (displayName != null && !displayName.isBlank()) {
            return displayName;
        }
        if (username != null && !username.isBlank()) {
            return username;
        }
        return sub == null ? "" : sub;
    }

    /** 用于审计字段的稳定标识（绝不随改名变化）。 */
    public String stableId() {
        return sub == null ? "" : sub;
    }
}
