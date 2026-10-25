package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 埋点配置新增/编辑请求（后台可视化维护）。
 */
@Data
public class TrackConfigSaveRequest {

    /** 应用标识 */
    @NotBlank(message = "appId 不能为空")
    private String appId;

    /** 事件名 */
    @NotBlank(message = "事件名不能为空")
    private String event;

    /** 事件说明 */
    private String eventDesc;

    /** 是否采集，默认开启 */
    private Boolean enabled = true;

    /** 采样率 [0,1] */
    @NotNull(message = "采样率不能为空")
    @DecimalMin(value = "0", message = "采样率不能小于 0")
    @DecimalMax(value = "1", message = "采样率不能大于 1")
    private BigDecimal sampleRate;

    /** 允许采集的维度白名单；空表示不限制 */
    private List<String> allowDimensions;

    /** 备注 */
    private String remark;
}
