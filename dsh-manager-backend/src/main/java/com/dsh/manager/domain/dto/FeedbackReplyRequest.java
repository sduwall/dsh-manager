package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 反馈回复/追评请求（管理员回复与用户追评共用结构，权限在 Controller 分流）。
 */
@Data
public class FeedbackReplyRequest {

    /** 回复内容（必填，≤500 字，与反馈正文上限一致） */
    @NotBlank(message = "回复内容不能为空")
    @Size(max = 500, message = "长度不能超过 500")
    private String content;
}
