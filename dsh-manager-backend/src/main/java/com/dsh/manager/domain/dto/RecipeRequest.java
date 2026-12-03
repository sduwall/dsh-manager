package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.List;

/**
 * 配方新增 / 编辑请求体（管控端）。
 *
 * <p>插件与技能分开传：{@code plugins} / {@code skills} 各是一组安装规格，
 * 分别落成 {@code tbl_profile_asset} 里 cap_type=PLUGIN / SKILL 的引用行。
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
    /** 插件安装规格列表。 */
    private List<String> plugins;
    /** 技能安装规格列表。 */
    private List<String> skills;
    /**
     * 适用 dsh 版本区间（{@code *}/空=不限制），如 {@code >=0.2.0-rc.2 <0.2.1}。
     * 保存前按 {@code DshVersionRange} 解析校验，非法表达式直接拒绝。
     */
    private String dshVersionRange;
    private Integer sortOrder;
    /** 1=上架 0=下架；留空默认上架。 */
    private Integer status;

    // ===== 授权（落 tbl_recipe_grant，一主体一行；管理隐含使用） =====

    /** 可管理该配方的全局角色编码。 */
    private List<String> manageRoles;
    /** 可使用该配方的全局角色编码。 */
    private List<String> useRoles;
    /** 可管理该配方的用户 sub。 */
    private List<String> manageUsers;
    /** 可使用该配方的用户 sub。 */
    private List<String> useUsers;
}
