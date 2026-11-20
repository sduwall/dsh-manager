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
    }
}
