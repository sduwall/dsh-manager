package com.dsh.manager.domain.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 模型列表查询条件（分页 + 显示/真实模型 ID 模糊筛选）。
 *
 * <p>{@code paged=false} 时返回全量（受服务端硬上限保护），用于下拉选择等无需翻页的场景；
 * 缺省为 true，保持既有分页行为不变。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ModelQueryCondition extends PageQuery {

    /** 显示模型 ID（模糊匹配） */
    private String displayModelId;

    /** 真实模型 ID（模糊匹配） */
    private String realModelId;

    /** 模型类型（模糊匹配） */
    private String modelType;

    /** 是否分页，默认 true；false 时忽略 page/size 返回全量 */
    private Boolean paged;

    /** 是否分页查询。 */
    public boolean paged() {
        return paged == null || paged;
    }

    /** 不分页时 page/size 无意义，跳过分页参数校验。 */
    @Override
    public void validate() {
        if (paged()) {
            super.validate();
        }
    }
}
