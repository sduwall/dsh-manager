package com.dsh.manager.domain.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 模型列表查询条件（分页 + 显示/真实模型 ID 模糊筛选）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ModelQueryCondition extends PageQuery {

    /** 显示模型 ID（模糊匹配） */
    private String displayModelId;

    /** 真实模型 ID（模糊匹配） */
    private String realModelId;
}
