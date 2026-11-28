package com.dsh.manager.domain.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 反馈列表查询条件（管理端分页查询）。
 *
 * <p>筛选维度按运维排查习惯补齐：提交人（ID/名称/部门/租户）、客户端（版本/IP/来源）、
 * 评分（单值或区间）、状态、问题类型、关键词、时间范围（提交/更新/回复）、
 * 回复情况（有无回复 / 回复人 / 回复内容关键词）。
 *
 * <p>各条件之间为 AND；同一维度的多个值（如状态列表）为 OR。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class FeedbackQueryCondition extends PageQuery {

    /** 评分精确筛选（1~5） */
    private Integer rating;

    /** 最低评分（含），1~5 */
    private Integer minRating;

    /** 最高评分（含），1~5 */
    private Integer maxRating;

    /** 处理状态（单个，PENDING / PROCESSING / DONE） */
    private String status;

    /** 处理状态列表（多个，OR 关系；与 status 同时存在时取并集） */
    private List<String> statuses;

    /** 来源（WEB / CLIENT） */
    private String source;

    /** 问题类型（CRASH / PERF_SLOW / FUNCTION_ERROR / DATA_ERROR / UI_UX / OTHER） */
    private String issueType;

    /** 反馈类型（ISSUE / SUGGESTION / EXPERIENCE / OTHER） */
    private String feedbackType;

    /** 严重程度（MINOR / NORMAL / MAJOR / BLOCKER） */
    private String severity;

    /** 模块/页面定位（模糊） */
    private String modulePath;

    /** 关键词（意见内容 / 联系方式 / 用户名 / 回复内容 模糊匹配） */
    private String keyword;

    /** 提交人用户 ID（精确） */
    private String userId;

    /** 提交人用户名（模糊） */
    private String userName;

    /** 部门（模糊） */
    private String department;

    /** 租户 ID（精确） */
    private String tenantId;

    /** 客户端版本（精确，如 0.3.10） */
    private String clientVersion;

    /** 提交端 IP（模糊） */
    private String ip;

    /** 提交起始时间（yyyy-MM-dd HH:mm:ss 或 yyyy-MM-dd） */
    private String startTime;

    /** 提交结束时间 */
    private String endTime;

    /** 更新起始时间（状态流转/回复导致的最近变更） */
    private String updateStartTime;

    /** 更新结束时间 */
    private String updateEndTime;

    /** 回复起始时间（按对话流消息时间过滤） */
    private String replyStartTime;

    /** 回复结束时间 */
    private String replyEndTime;

    /**
     * 回复筛选：true=只看有回复的，false=只看无回复的，null=不过滤。
     * 「回复」指用户追评 + 管理员回复，不含 SYSTEM 状态轨迹。
     */
    private Boolean hasReply;

    /** 回复人 ID（精确匹配对话流 sender_id） */
    private String replyUserId;

    /** 回复内容关键词（模糊匹配对话流 dsh_content） */
    private String replyKeyword;

    /** 对话消息类型（USER 用户追评 / ADMIN 管理员回复 / SYSTEM 状态轨迹），仅回复流水使用 */
    private String senderType;

    /** 排序字段：createTime（默认）/ updateTime / rating */
    private String orderBy;

    /** 排序方向：asc / desc（默认 desc） */
    private String orderDirection;

    /**
     * 服务端注入的「只看自己」隔离条件（当前用户 OIDC sub）。
     *
     * <p>无 {@code feedback:manage} 权限的普通用户只能看自己提交的反馈；
     * 管理员为 null（看全部）。此字段由 Controller 每次请求强制覆盖，
     * 前端传参无法伪造——即使请求体带同名字段也会被重写。
     */
    private String ownerSub;
}
