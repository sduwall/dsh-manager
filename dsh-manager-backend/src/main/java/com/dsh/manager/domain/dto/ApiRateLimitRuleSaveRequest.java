package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 限流规则保存请求（新增 / 编辑共用）。
 */
@Data
public class ApiRateLimitRuleSaveRequest {

    /** 规则名称 */
    @NotBlank(message = "规则名称不能为空")
    private String name;

    /** Ant 风格路径匹配 */
    @NotBlank(message = "路径匹配不能为空")
    private String pathPattern;

    /** 限流维度：IP / TOKEN / CLIENT / GLOBAL */
    @NotBlank(message = "限流维度不能为空")
    private String scope;

    /** 窗口内允许的最大请求数（1~100000） */
    @NotNull(message = "限流次数不能为空")
    @Min(value = 1, message = "限流次数至少 1")
    @Max(value = 100000, message = "限流次数过大")
    private Integer limitCount;

    /** 限流窗口（秒，1~86400） */
    @NotNull(message = "限流窗口不能为空")
    @Min(value = 1, message = "限流窗口至少 1 秒")
    @Max(value = 86400, message = "限流窗口至多 1 天")
    private Integer windowSeconds;

    /** 是否启用 */
    private Boolean enabled = true;
}
