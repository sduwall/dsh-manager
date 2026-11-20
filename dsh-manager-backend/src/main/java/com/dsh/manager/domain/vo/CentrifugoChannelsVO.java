package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Centrifugo 频道列表。由 {@code /api/channels} 的 channels map 映射而来。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CentrifugoChannelsVO {

    private boolean enabled;

    /** 频道总数。 */
    private int total;

    /** 频道明细，按订阅数倒序。 */
    private List<Channel> channels;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Channel {
        /** 频道名，如 dsh:capability:catalog。 */
        private String name;
        /** 订阅该频道的连接数。 */
        private long numClients;
    }
}
