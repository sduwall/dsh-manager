package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.List;

/**
 * 配方新增 / 编辑请求体（管控端）。
 *
 * <p>{@code bundles} 由前端按行编辑，落库时序列化为 JSON 数组字符串。
 */
@Data
public class RecipeRequest {

    /** 编辑时必填；新增时留空。 */
    private Long id;

    /** 配方唯一码，新增必填。 */
    private String recipeCode;
    private String titleZh;
    private String titleEn;
    private String descZh;
    private String descEn;
    private String suggestedProfile;
    private List<String> bundles;
    private Integer sortOrder;
    /** 1=上架 0=下架；留空默认上架。 */
    private Integer status;
}
