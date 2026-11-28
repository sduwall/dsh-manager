package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 反馈回复数聚合结果（列表页批量统计，配合 {@code @MapKey} 使用）。
 */
@Data
public class FeedbackReplyCountVO {

    private Long feedbackId;

    private Integer cnt;
}
