package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 依赖服务一行（聚合口径）。
 *
 * <p>同一个 MySQL / Redis 节点会被每台后端实例各探测一次，这里按 kind+address 合并，
 * 用「几台实例可达」而不是刷 N 行同样的检查项来表达多实例下的真实情况。
 */
@Data
public class DependencyVO {

    /** MYSQL / REDIS / CENTRIFUGO / OIDC。 */
    private String kind;

    private String name;

    private String address;

    /** 全部实例合并后的最差状态：DOWN > WARN > OK，全 SKIP 则为 SKIP。 */
    private String status;

    private String detail;

    private Long latencyMs;

    /** 上报了该项的实例数（离线实例的最后快照也算，便于排障）。 */
    private int instances;

    private int okInstances;

    private int warnInstances;

    private int downInstances;

    /** 逐实例的探测结果，点开某一行时展示「谁报的、各自什么情况」。 */
    private List<DependencyProbeVO> probes = new ArrayList<>();
}
