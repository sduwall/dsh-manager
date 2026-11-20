package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Centrifugo 节点概览。由 {@code /api/info} 的 nodes[] 聚合而来。
 *
 * <p>enabled=false 表示通道未配置或调用失败，前端据此展示降级提示，不报错。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CentrifugoInfoVO {

    private boolean enabled;

    /** 节点数（单实例通常为 1）。 */
    private int nodeCount;

    /** 在线连接总数（跨节点求和）。 */
    private long numClients;

    /** 在线用户总数（跨节点求和）。 */
    private long numUsers;

    /** 活跃频道总数（跨节点求和）。 */
    private long numChannels;

    /** 各节点明细。 */
    private List<Node> nodes;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Node {
        private String name;
        private String version;
        private long numClients;
        private long numUsers;
        private long numChannels;
        private long uptime;
    }
}
