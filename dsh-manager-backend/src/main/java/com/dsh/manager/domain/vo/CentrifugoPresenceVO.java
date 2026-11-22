package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Centrifugo 指定频道的在线连接。由 {@code /api/presence} 的 presence map 映射而来。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CentrifugoPresenceVO {

    private boolean enabled;

    /** 查询的频道。 */
    private String channel;

    /** 在线连接数。 */
    private int total;

    /** 连接明细。 */
    private List<Client> clients;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Client {
        /** Centrifugo 用户 ID（后端签发 token 时用 OIDC stableId）。 */
        private String user;
        /** Centrifugo 连接 ID，断开单个连接时与 user 一起传。 */
        private String client;
        /** 用户展示名（来自 token info claim 的 user_name，可能为空）。 */
        private String userName;
        /** 客户端名称（来自 token info claim 的 client_name，可能为空）。 */
        private String clientName;
        /** 客户端版本（来自 token info claim 的 client_version，可能为空）。 */
        private String clientVersion;
        /** 客户端本机 IP（来自 token info claim 的 client_ip，客户端自报，可能为空）。 */
        private String clientIp;
        /** 客户端物理网卡 MAC（来自 token info claim 的 client_mac，客户端自报，可能为空）。 */
        private String clientMac;
        /** 客户端当前 profile 名（来自 token info claim 的 client_profile，可能为空）。 */
        private String clientProfile;
        /** 客户端当前工作台码（来自 token info claim 的 client_workspace，空表示普通模式）。 */
        private String clientWorkspace;
    }
}
