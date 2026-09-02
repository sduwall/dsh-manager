package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 能力生态分析 · 核心指标卡（4 块）。
 *
 * <p>所有比值字段为百分比，保留 1 位小数；正值上升、负值下降。
 */
@Data
public class CapabilityOverviewVO {

    /** 统计类型：PLUGIN / SKILL */
    private String type;

    /** 当前上线总数 */
    private int count;

    /** 统计周期内累计安装次数 */
    private long installCount;

    /** 统计周期内累计调用次数 */
    private long invokeCount;

    /** 安装成功率 % */
    private double useRatio;

    /** 数量 · 周环比 */
    private double weekRatio;

    /** 安装次数 · 周环比 */
    private double installWeekRatio;

    /** 调用次数 · 周环比 */
    private double invokeWeekRatio;

    /** 安装成功率 · 周环比 */
    private double useRatioWeekRatio;
}
