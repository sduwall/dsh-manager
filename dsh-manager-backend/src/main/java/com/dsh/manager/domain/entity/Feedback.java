package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 意见反馈实体（对应 {@code tbl_feedback}）。
 *
 * <p>{@code fingerprint} 为前端幂等键，DB 唯一索引兜底，重复提交（网络重试、
 * 连点）不会产生重复记录。
 */
@Data
@TableName("tbl_feedback")
public class Feedback {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 评分 1~5（1 很糟糕 / 2 不满意 / 3 一般般 / 4 满意 / 5 超级赞） */
    private Integer rating;

    /** 评分文案快照（避免历史数据受文案调整影响） */
    private String ratingLabel;

    /** 意见建议（选填） */
    @TableField("dsh_content")
    private String content;

    /** 问题类型（逗号分隔 code，低分场景归类） */
    private String issueTypes;

    /** 反馈类型：ISSUE问题/SUGGESTION建议/EXPERIENCE体验/OTHER其他 */
    @TableField("dsh_feedback_type")
    private String feedbackType;

    /** 严重程度：MINOR轻微/NORMAL一般/MAJOR严重/BLOCKER阻塞 */
    @TableField("dsh_severity")
    private String severity;

    /** 模块/页面定位（用户填写发生问题的功能页面） */
    private String modulePath;

    /** 联系方式（选填） */
    @TableField("dsh_contact")
    private String contact;

    /** 提交方版本号 */
    private String clientVersion;

    /** 来源：WEB / CLIENT */
    @TableField("dsh_source")
    private String source;

    /** 环境信息（UA/分辨率/页面地址，由提交端采集） */
    private String envInfo;

    /** 提交端 IP（X-Forwarded-For 首段） */
    @TableField("dsh_ip")
    private String ip;

    /** 处理状态：PENDING / PROCESSING / DONE */
    @TableField("dsh_status")
    private String status;

    /** 幂等键 */
    private String fingerprint;

    /** 用户ID（参考 tbl_client_session_report，由客户端登录态携带，WEB 管控台一般为空） */
    private String userId;

    /** 用户名 */
    private String userName;

    /** 部门 */
    private String department;

    /** 租户ID */
    private String tenantId;

    private String createBy;
    private String updateBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
