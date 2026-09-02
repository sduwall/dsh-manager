package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 反馈统计概览（列表页顶部卡片）。
 *
 * <p>统计范围与列表筛选条件一致，便于「筛选后概览随之变化」。
 */
@Data
public class FeedbackSummaryVO {

    /** 反馈总数 */
    private long total;

    /** 平均评分（保留 1 位小数；无数据时为 0） */
    private double avgRating;

    /** 待处理数量 */
    private long pendingCount;

    /** 处理中数量 */
    private long processingCount;

    /** 已处理数量 */
    private long doneCount;

    /** 低分数量（评分 ≤ 2） */
    private long lowRatingCount;
}
