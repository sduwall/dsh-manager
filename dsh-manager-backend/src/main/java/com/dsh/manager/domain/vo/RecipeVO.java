package com.dsh.manager.domain.vo;

import com.dsh.manager.domain.entity.Recipe;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 配方广场条目视图（客户端拉取与管理端列表共用）。
 *
 * <p>字段命名即 JSON 输出名。{@code plugins} / {@code skills} 由 {@code tbl_profile_asset}
 * （owner_type=RECIPE）的引用行按类型回填（{@link #applyAssets(List)}）。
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
    /** 插件安装规格（管控端按类型分开维护）。 */
    private List<String> plugins = new ArrayList<>();
    /** 技能安装规格（管控端按类型分开维护）。 */
    private List<String> skills = new ArrayList<>();
    /** 适用 dsh 版本区间（{@code *}=不限制）；配置时用它和各插件/技能的区间做兼容预检。 */
    private String dshVersionRange;
    private Integer sortOrder;
    private Integer status;
    private LocalDateTime updateTime;

    /** 可管理该配方的全局角色编码。 */
    private List<String> manageRoles = new ArrayList<>();
    /** 可使用该配方的全局角色编码。 */
    private List<String> useRoles = new ArrayList<>();
    /** 可管理该配方的用户 sub。 */
    private List<String> manageUsers = new ArrayList<>();
    /** 可使用该配方的用户 sub。 */
    private List<String> useUsers = new ArrayList<>();
    /** 当前身份对该配方的有效权限（后端算好，前端不自行推断）。 */
    private Boolean canManage = Boolean.FALSE;
    private Boolean canUse = Boolean.FALSE;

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
        v.setDshVersionRange(e.getDshVersionRange());
        v.setSortOrder(e.getSortOrder());
        v.setStatus(e.getStatus());
        v.setUpdateTime(e.getUpdateTime());
        return v;
    }

    /**
     * 用引用行回填：技能进 {@code skills}，其余（插件/历史未解析规格）进 {@code plugins}。
     */
    public void applyAssets(List<com.dsh.manager.domain.entity.ProfileAsset> assets) {
        plugins = new ArrayList<>();
        skills = new ArrayList<>();
        if (assets == null) {
            return;
        }
        for (com.dsh.manager.domain.entity.ProfileAsset a : assets) {
            if (a == null || a.getSpec() == null || a.getSpec().isBlank()) {
                continue;
            }
            String spec = a.getSpec();
            if (com.dsh.manager.domain.entity.ProfileAsset.CAP_SKILL.equals(a.getCapType())) {
                if (!skills.contains(spec)) {
                    skills.add(spec);
                }
            } else if (!plugins.contains(spec)) {
                plugins.add(spec);
            }
        }
    }

    /** 用授权行回填四组主体（管控端编辑回显用；客户端拉到的是过滤后的列表，不看这些字段）。 */
    public void applyGrants(List<com.dsh.manager.domain.entity.RecipeGrant> grants) {
        manageRoles = new ArrayList<>();
        useRoles = new ArrayList<>();
        manageUsers = new ArrayList<>();
        useUsers = new ArrayList<>();
        if (grants == null) {
            return;
        }
        for (com.dsh.manager.domain.entity.RecipeGrant g : grants) {
            if (g == null || g.getPrincipalId() == null || g.getPrincipalId().isBlank()) {
                continue;
            }
            String id = g.getPrincipalId();
            boolean manage = com.dsh.manager.domain.entity.RecipeGrant.PERM_MANAGE.equals(g.getPermission());
            if (com.dsh.manager.domain.entity.RecipeGrant.TYPE_ROLE.equals(g.getPrincipalType())) {
                append(manage ? manageRoles : useRoles, id);
            } else if (com.dsh.manager.domain.entity.RecipeGrant.TYPE_USER.equals(g.getPrincipalType())) {
                append(manage ? manageUsers : useUsers, id);
            }
        }
    }

    private static void append(List<String> target, String id) {
        if (!target.contains(id)) {
            target.add(id);
        }
    }
}
