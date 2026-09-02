package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 意见反馈展示对象（管理端列表用）。
 */
@Data
public class FeedbackVO {

    private Long id;

    /** 评分 1~5 */
    private Integer rating;

    /** 评分文案（很糟糕/不满意/一般般/满意/超级赞） */
    private String ratingLabel;

    /** 意见建议 */
    private String content;

    /** 问题类型 code 列表 */
    private List<String> issueTypes;

    /** 问题类型中文名（便于列表直接展示） */
    private String issueTypeLabels;

    /** 联系方式 */
    private String contact;

    /** 提交方版本号 */
    private String clientVersion;

    /** 来源：WEB / CLIENT */
    private String source;

    /** 环境信息 */
    private String envInfo;

    /** 提交端 IP */
    private String ip;

    /** 用户ID */
    private String userId;

    /** 用户名 */
    private String userName;

    /** 部门 */
    private String department;

    /** 租户ID */
    private String tenantId;

    /** 处理状态 */
    private String status;

    /** 处理状态文案（待处理/处理中/已处理） */
    private String statusLabel;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    /** 最近更新时间（状态流转后刷新） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
