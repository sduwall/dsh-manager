package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 全部后端实例的聚合视图（「运行状态」页首屏）。
 *
 * <p>前端与后端分离部署、后端又多台时，单个实例的自检数据会随负载均衡抖动：
 * 刷新一次看到 A 机器的磁盘，再刷新看到 B 机器的堆。这里把所有在线实例汇总，
 * 页面先给整体结论，再按实例下钻，避免把「一台机器」误读成「整个平台」。
 */
@Data
public class InstanceOverviewVO {

    private LocalDateTime generatedAt;

    private int total;

    private int online;

    private int offline;

    /** 全部实例里最差的状态：DOWN > WARN > OK；无实例时为 UNKNOWN。 */
    private String worstStatus;

    /** 版本 → 实例数，用于发现「滚动升级卡住一半」这种问题。 */
    private Map<String, Integer> versions = new LinkedHashMap<>();

    private List<InstanceStatusVO> instances = new ArrayList<>();

    /**
     * 依赖服务：MySQL / Redis 节点、Centrifugo、OIDC 认证服务。
     *
     * <p>页面上单独一块，避免「只有实例列表」时看不出后端到底依赖了什么、哪台挂了。
     */
    private List<DependencyVO> dependencies = new ArrayList<>();
}
