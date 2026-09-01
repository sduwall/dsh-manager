package com.dsh.manager.domain.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 反馈列表查询条件（管理端分页查询）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class FeedbackQueryCondition extends PageQuery {

    /** 评分筛选（1~5） */
    private Integer rating;

    /** 处理状态（PENDING / PROCESSING / DONE） */
    private String status;

    /** 来源（WEB / CLIENT） */
    private String source;

    /** 关键词（意见建议内容模糊匹配） */
    private String keyword;

    /** 起始时间（yyyy-MM-dd HH:mm:ss 或 yyyy-MM-dd） */
    private String startTime;

    /** 结束时间（yyyy-MM-dd HH:mm:ss 或 yyyy-MM-dd） */
    private String endTime;
}
