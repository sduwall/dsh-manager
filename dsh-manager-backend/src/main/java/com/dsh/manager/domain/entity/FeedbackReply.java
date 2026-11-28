package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 反馈对话流消息（对应 {@code tbl_feedback_reply}）。
 *
 * <p>一条记录 = 聊天记录里的一条消息。{@code senderType} 区分：
 * USER（用户追评）/ ADMIN（管理员回复）/ SYSTEM（状态流转轨迹）。
 */
@Data
@TableName("tbl_feedback_reply")
public class FeedbackReply {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属反馈 ID */
    private Long feedbackId;

    /** 发送方类型：USER / ADMIN / SYSTEM */
    private String senderType;

    /** 发送方 OIDC sub */
    private String senderId;

    /** 发送方展示名 */
    private String senderName;

    /** 消息内容 */
    @TableField("dsh_content")
    private String content;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;
}
