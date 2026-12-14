package com.dsh.manager.domain.dto;

import java.util.List;

/**
 * 从 HTTP 请求参数构建 {@link ClientAccessContext} 的统一入口。
 *
 * <p>市场目录查询与包下载两处都需要同一组客户端自报维度，集中在这里避免参数漂移。
 * 客户端上下文由客户端自报（软管控），服务端不做可信背书；空值参与判定时视为不命中。
 *
 * <p>重载 {@link #of(String, String, String, String, String, String, String, List, List)}
 * 用于补入服务端身份（sub / 用户名 / 用户组 / 角色），支撑「指定用户组、角色或用户可用」的强判定维度。
 */
public final class ClientAccessContextResolver {

    private ClientAccessContextResolver() {
    }

    /** 空上下文（参数全缺失）。 */
    public static ClientAccessContext of(String clientMac, String clientIp, String clientUser,
                                         String clientTenant, String clientWorkspace) {
        return of(clientMac, clientIp, clientUser, clientTenant, clientWorkspace, null, null, null, null);
    }

    /**
     * 带服务端身份的上下文：客户端自报维度 + 登录身份（sub / username / 组 / 角色）。
     * 身份字段全部来自 OIDC token 与本机分组表，客户端不可伪造。
     */
    public static ClientAccessContext of(String clientMac, String clientIp, String clientUser,
                                         String clientTenant, String clientWorkspace,
                                         String sub, String username,
                                         List<String> groups, List<String> roles) {
        return ClientAccessContext.builder()
                .mac(clean(clientMac))
                .ip(clean(clientIp))
                .user(clean(clientUser))
                .tenant(clean(clientTenant))
                .workspace(clean(clientWorkspace))
                .sub(clean(sub))
                .username(clean(username))
                .groups(cleanList(groups))
                .roles(cleanList(roles))
                .build();
    }

    private static String clean(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static List<String> cleanList(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.stream()
                .filter(v -> v != null && !v.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }
}
