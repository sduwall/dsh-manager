package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 反馈对话流消息展示对象。
 *
 * <p>{@code mine} 由服务端按当前查看者注入：前端据此把消息渲染在聊天窗左侧/右侧，
 * 避免各端自行比对 senderId 造成口径不一致。
 */
@Data
public class FeedbackReplyVO {

    private Long id;

    private Long feedbackId;

    /** USER / ADMIN / SYSTEM */
    private String senderType;

    /** 发送方展示名（SYSTEM 为操作人） */
    private String senderName;

    private String content;

    /** 当前查看者是否为该消息发送方 */
    private boolean mine;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;
}
