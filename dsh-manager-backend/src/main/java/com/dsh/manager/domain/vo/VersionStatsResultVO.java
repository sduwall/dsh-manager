package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 版本分布统计结果 VO。
 *
 * <p>{@code list} 为按版本聚合的装机分布；顶部字段为跨版本汇总 KPI，
 * 便于前端直接展示而不必二次累加（且保证与列表同一数据快照）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VersionStatsResultVO {

    private List<VersionStatVO> list;

    /** 活跃设备总数（去重，窗口内有登录）。 */
    private long totalDevices;

    /** 在线设备总数（去重，当前 ONLINE）。 */
    private long onlineDevices;

    /** 会话总次数（窗口内上报的会话行数，流量指标）。 */
    private long sessionTotal;

    /** 最新版本字符串（取自发布说明；无已发布版本时为 null）。 */
    private String latestVersion;

    /** 最新覆盖率 = 最新版本设备数 / totalDevices，0~1（保留 3 位小数）。 */
    private double latestCoverageRatio;
}
