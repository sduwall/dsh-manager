package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 能力生态分析 · 核心指标卡（4 块）。
 *
 * <p>所有比值字段保留 1 位小数；正值上升、负值下降。
 * 环比为 null 表示上期无数据（属"新增"，无法计算增长率），由前端显示「新增」而非 0.0%。
 *
 * <p>各卡口径（2026-09-06 对齐）：
 * <ul>
 *   <li>count = 窗口内<b>有效</b>能力项数（存在用户已安装成功且未卸载），随窗口变化；</li>
 *   <li>installCount = 窗口内安装操作次数（含失败）；</li>
 *   <li>invokeCount = 窗口内调用次数（含失败）；</li>
 *   <li>useRatio = 安装成功次数 / 安装操作次数。</li>
 * </ul>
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

    /** 安装成功率 %（窗口内无安装时为 null） */
    private Double useRatio;

    /** 有效能力项数 · 环比 %（上期为 0 时无法计算增长率，返回 null 表示"新增"） */
    private Double weekRatio;

    /** 安装次数 · 环比 %（上期为 0 时为 null） */
    private Double installWeekRatio;

    /** 调用次数 · 环比 %（上期为 0 时为 null） */
    private Double invokeWeekRatio;

    /** 安装成功率 · 百分点差（如 94.2 → 95.6 记为 +1.4；不是相对增长率） */
    private Double useRatioWeekRatio;
}
