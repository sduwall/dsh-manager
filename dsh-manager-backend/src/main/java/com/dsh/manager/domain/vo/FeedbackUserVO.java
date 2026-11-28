package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 反馈用户聚合行：管控端「用户会话」tab 左侧列表。
 *
 * <p>按反馈表 user_id 分组，一条记录代表一个提交过反馈的用户，
 * 带出反馈数、对话消息数与最近互动时间，便于管理员挑用户看完整会话。
 */
@Data
public class FeedbackUserVO {

    /** 用户 sub（与 tbl_feedback.user_id 一致） */
    private String userId;

    /** 用户展示名 */
    private String userName;

    /** 部门 */
    private String department;

    /** 租户 */
    private String tenantId;

    /** 该用户反馈数 */
    private Integer feedbackCount;

    /** 该用户对话消息数（USER + ADMIN，不含 SYSTEM 轨迹） */
    private Integer replyCount;

    /** 最近互动时间：反馈更新或最后一条回复时间的较大值 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime lastTime;
}
