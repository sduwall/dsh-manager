package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 某个实例对某个依赖节点的一次探测结果。
 *
 * <p>页面点开「数据库 10.0.0.12:3306」时，展示的就是这台节点在各实例眼里的样子：
 * 谁连得上、谁连不上、各自耗时多少，避免只看到一个合并后的「DOWN」却不知道是谁报的。
 */
@Data
public class DependencyProbeVO {

    private String instanceId;

    private String serviceName;

    /** OK / WARN / DOWN / SKIP。 */
    private String status;

    private String detail;

    private Long latencyMs;
}
