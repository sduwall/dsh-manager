package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 限流兜底设置保存请求（管理端实时修改并落库）。
 */
@Data
public class RateLimitSettingSaveRequest {

    /** 兜底计数器类型：DB / LOCAL */
    @NotBlank(message = "兜底类型不能为空")
    private String fallback;

    /** 本地兜底(LOCAL)时的集群机器个数（1~1000） */
    @NotNull(message = "机器个数不能为空")
    @Min(value = 1, message = "机器个数至少 1")
    @Max(value = 1000, message = "机器个数过大")
    private Integer nodeCount;
}
