package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户会话时间线消息：跨多条反馈合并成一条聊天记录。
 *
 * <p>一条消息有两种来源：
 * <ul>
 *   <li>{@code FEEDBACK}：反馈原始正文，id 即反馈 ID；</li>
 *   <li>{@code REPLY}：对话流消息（用户追评 / 管理员回复 / 系统轨迹），id 即回复 ID。</li>
 * </ul>
 * 两种消息都带 feedbackId，管理员可在会话里针对某条反馈直接回复。
 */
@Data
public class FeedbackTimelineMessageVO {

    /** FEEDBACK 原始反馈 / REPLY 对话消息 */
    private String kind;

    /** FEEDBACK=反馈ID，REPLY=回复ID */
    private Long id;

    /** 所属反馈 ID（回复定位用） */
    private Long feedbackId;

    /** REPLY 的发送方 USER / ADMIN / SYSTEM；FEEDBACK 固定 USER */
    private String senderType;

    /** 显示名 */
    private String senderName;

    /** 消息正文 */
    private String content;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    /** 所属反馈评分 */
    private Integer rating;

    /** 所属反馈状态 */
    private String status;

    /** 状态文案（Service 填充） */
    private String statusLabel;

    /** 反馈来源 WEB / CLIENT */
    private String source;

    /** 反馈类型文案（问题反馈/功能建议/体验优化/其他） */
    private String feedbackTypeLabel;

    /** 严重程度文案（轻微/一般/严重/阻塞） */
    private String severityLabel;

    /** 模块/页面定位 */
    private String modulePath;

    /** 所属反馈的截图附件（仅 FEEDBACK 消息带） */
    private java.util.List<FeedbackAttachmentVO> attachments;
}
