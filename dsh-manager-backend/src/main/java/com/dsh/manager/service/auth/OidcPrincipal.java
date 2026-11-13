package com.dsh.manager.service.auth;

/**
 * 从标准 OIDC access_token 解析出的调用方身份（不依赖任何私有用户目录）。
 *
 * @param sub              IdP 中的稳定用户标识，写入审计/上传/下载记录
 * @param username         {@code preferred_username}
 * @param displayName      {@code name}，为空时回退 username
 * @param email            {@code email}，可为空
 * @param clientId         发起授权的 OIDC 客户端（SPA / 桌面端）
 * @param scope            access_token 的 scope
 * @param expiresAt        exp（epoch 秒）
 */
public record OidcPrincipal(String sub, String username, String displayName, String email,
                           String clientId, String scope, long expiresAt) {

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
