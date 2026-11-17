package com.dsh.manager.domain.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 反馈列表查询条件（管理端分页查询）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class FeedbackQueryCondition extends PageQuery {

    /** 评分筛选（1~5） */
    private Integer rating;

    /** 处理状态（PENDING / PROCESSING / DONE） */
    private String status;

    /** 来源（WEB / CLIENT） */
    private String source;

    /** 问题类型（CRASH / PERF_SLOW / FUNCTION_ERROR / DATA_ERROR / UI_UX / OTHER） */
    private String issueType;

    /** 关键词（意见内容 / 联系方式 / 用户名 模糊匹配） */
    private String keyword;

    /** 起始时间（yyyy-MM-dd HH:mm:ss 或 yyyy-MM-dd） */
    private String startTime;

    /** 结束时间（yyyy-MM-dd HH:mm:ss 或 yyyy-MM-dd） */
    private String endTime;

    /**
     * 服务端注入的「只看自己」隔离条件（当前用户 OIDC sub）。
     *
     * <p>无 {@code feedback:manage} 权限的普通用户只能看自己提交的反馈；
     * 管理员为 null（看全部）。此字段由 Controller 每次请求强制覆盖，
     * 前端传参无法伪造——即使请求体带同名字段也会被重写。
     */
    private String ownerSub;
}
