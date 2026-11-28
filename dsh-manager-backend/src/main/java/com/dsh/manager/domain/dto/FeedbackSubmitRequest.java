package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 意见反馈提交请求 DTO。
 *
 * <p>评分必填（1~5），其余均选填——保证最低反馈门槛（只点星也能提交）。
 * {@code fingerprint} 为前端生成的幂等键，用于网络重试/连点去重。
 */
@Data
public class FeedbackSubmitRequest {

    /** 评分（必填，1~5） */
    @NotNull(message = "不能为空")
    @Min(value = 1, message = "评分范围为 1~5")
    @Max(value = 5, message = "评分范围为 1~5")
    private Integer rating;

    /** 意见建议（选填，≤500 字） */
    @Size(max = 500, message = "长度不能超过 500")
    private String content;

    /** 问题类型 code 列表（选填，低分场景归类） */
    private List<@Size(max = 32, message = "类型长度超限") String> issueTypes;

    /** 反馈类型（选填，单值：ISSUE/SUGGESTION/EXPERIENCE/OTHER） */
    @Size(max = 24, message = "长度不能超过 24")
    private String feedbackType;

    /** 严重程度（选填，单值：MINOR/NORMAL/MAJOR/BLOCKER） */
    @Size(max = 16, message = "长度不能超过 16")
    private String severity;

    /** 模块/页面定位（选填，发生问题的功能页面） */
    @Size(max = 128, message = "长度不能超过 128")
    private String modulePath;

    /** 联系方式（选填） */
    @Size(max = 64, message = "长度不能超过 64")
    private String contact;

    /** 提交方版本号（选填） */
    @Size(max = 64, message = "长度不能超过 64")
    private String clientVersion;

    /** 来源：WEB / CLIENT（缺省 WEB） */
    @Size(max = 16, message = "长度不能超过 16")
    private String source;

    /** 环境信息（选填，UA/分辨率/页面地址） */
    @Size(max = 1000, message = "长度不能超过 1000")
    private String envInfo;

    /** 幂等键（选填，缺失时由服务端生成，失去去重能力但不影响提交） */
    @Size(max = 64, message = "长度不能超过 64")
    private String fingerprint;

    /** 用户 ID：服务端一律用 OIDC token 的 sub 覆盖，客户端传值不生效 */
    @Size(max = 64, message = "长度不能超过 64")
    private String userId;

    /** 用户名：服务端一律用 OIDC token 的展示名覆盖，客户端传值不生效 */
    @Size(max = 128, message = "长度不能超过 128")
    private String userName;

    /** 部门（选填） */
    @Size(max = 128, message = "长度不能超过 128")
    private String department;

    /** 租户ID（选填） */
    @Size(max = 64, message = "长度不能超过 64")
    private String tenantId;
}
