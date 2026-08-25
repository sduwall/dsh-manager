package com.dsh.manager.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 模型新增/编辑请求 DTO。
 *
 * <p>createBy/updateBy 由服务端取登录用户名写入，前端不传。
 */
@Data
public class ModelSaveRequest {

    /** 显示模型 ID（必填，未删除范围内唯一） */
    @NotBlank(message = "不能为空")
    @Size(max = 128, message = "长度不能超过 128")
    private String displayModelId;

    /** 真实模型 ID（必填） */
    @NotBlank(message = "不能为空")
    @Size(max = 128, message = "长度不能超过 128")
    private String realModelId;

    /** 模型类型（选填，如 文本、多模态） */
    @Size(max = 32, message = "长度不能超过 32")
    private String modelType;

    /** 生效时间区间列表（每天小时，左闭右开）；为空表示全天生效 */
    @Valid
    private List<EffectivePeriod> effectivePeriods;

    /** 备注 */
    @Size(max = 512, message = "长度不能超过 512")
    private String remark;
}
