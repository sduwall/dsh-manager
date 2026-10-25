package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 反馈处理状态流转请求。
 */
@Data
public class FeedbackStatusUpdateRequest {

    /** 目标状态：PENDING / PROCESSING / DONE */
    @NotBlank(message = "处理状态不能为空")
    private String status;
}
