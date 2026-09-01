package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 意见反馈提交结果（回执）。
 *
 * <p>{@code duplicated=true} 表示命中幂等键直接返回原记录，前端可提示"已收到过相同反馈"。
 */
@Data
@AllArgsConstructor
public class FeedbackSubmitVO {

    private Long id;

    private boolean duplicated;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;
}
