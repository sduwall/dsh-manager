package com.dsh.manager.domain.dto;

/**
 * 从 HTTP 请求参数构建 {@link ClientAccessContext} 的统一入口。
 *
 * <p>市场目录查询与包下载两处都需要同一组客户端自报维度，集中在这里避免参数漂移。
 * 客户端上下文由客户端自报（软管控），服务端不做可信背书；空值参与判定时视为不命中。
 */
public final class ClientAccessContextResolver {

    private ClientAccessContextResolver() {
    }

    /** 空上下文（参数全缺失）。 */
    public static ClientAccessContext of(String clientMac, String clientIp, String clientUser,
                                         String clientTenant, String clientWorkspace) {
        return ClientAccessContext.builder()
                .mac(clean(clientMac))
                .ip(clean(clientIp))
                .user(clean(clientUser))
                .tenant(clean(clientTenant))
                .workspace(clean(clientWorkspace))
                .build();
    }

    private static String clean(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
