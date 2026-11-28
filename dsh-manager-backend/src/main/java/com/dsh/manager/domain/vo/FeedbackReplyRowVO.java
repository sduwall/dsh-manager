package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 回复流水行：一条对话消息 + 所属反馈摘要。
 *
 * <p>用于管控端「反馈会话」页的回复流水 tab：一条回复一行，
 * 同时带出反馈的评分/状态/提交人，便于定位上下文并跳详情页。
 */
@Data
public class FeedbackReplyRowVO {

    /** 回复消息 ID */
    private Long id;

    /** 所属反馈 ID */
    private Long feedbackId;

    /** 发送方 USER / ADMIN / SYSTEM */
    private String senderType;

    /** 发送方 OIDC sub */
    private String senderId;

    /** 发送方展示名 */
    private String senderName;

    /** 消息内容 */
    private String content;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    /** 所属反馈评分 */
    private Integer rating;

    /** 所属反馈状态 code */
    private String status;

    /** 所属反馈状态文案（Service 填充） */
    private String statusLabel;

    /** 反馈提交人 sub */
    private String userId;

    /** 反馈提交人名 */
    private String userName;

    /** 原始反馈正文（上下文预览） */
    private String feedbackContent;

    /** 反馈来源 WEB / CLIENT */
    private String source;
}
