package com.dsh.manager.domain.vo;

import com.dsh.manager.domain.entity.Recipe;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 配方广场条目视图（客户端拉取与管理端列表共用）。
 *
 * <p>字段命名即 JSON 输出名。{@code bundles} 由库中 {@code bundles_json} 解析而来；
 * 解析失败时降级为空列表，避免一条坏数据打挂整个市场列表。
 */
@Data
public class RecipeVO {

    private Long id;
    private String recipeCode;
    private String titleZh;
    private String titleEn;
    private String descZh;
    private String descEn;
    private String suggestedProfile;
    private List<String> bundles = new ArrayList<>();
    private Integer sortOrder;
    private Integer status;
    private LocalDateTime updateTime;

    public static RecipeVO from(Recipe e) {
        if (e == null) {
            return null;
        }
        RecipeVO v = new RecipeVO();
        v.setId(e.getId());
        v.setRecipeCode(e.getRecipeCode());
        v.setTitleZh(e.getTitleZh());
        v.setTitleEn(e.getTitleEn());
        v.setDescZh(e.getDescZh());
        v.setDescEn(e.getDescEn());
        v.setSuggestedProfile(e.getSuggestedProfile());
        v.setBundles(parseBundles(e.getBundlesJson()));
        v.setSortOrder(e.getSortOrder());
        v.setStatus(e.getStatus());
        v.setUpdateTime(e.getUpdateTime());
        return v;
    }

    /** 解析 JSON 数组字符串；非数组元素转字符串，空/非法返回空列表。 */
    static List<String> parseBundles(String json) {
        List<String> result = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return result;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode node =
                    new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
            if (node != null && node.isArray()) {
                for (com.fasterxml.jackson.databind.JsonNode el : node) {
                    result.add(el.isTextual() ? el.asText() : el.toString());
                }
            }
        } catch (Exception ignored) {
            // 坏数据降级为空列表，由管控端重新编辑修正
        }
        return result;
    }
}
