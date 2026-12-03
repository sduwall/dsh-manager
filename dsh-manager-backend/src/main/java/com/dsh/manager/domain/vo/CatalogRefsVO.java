package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 插件/技能被工作台引用的明细（「插件与技能管理」页的「引用」按钮数据源）。
 *
 * <p>引用关系存在 {@code tbl_profile_asset} 里（一能力一行，带 cap_code / entry_id），
 * 值取目录条目的 {@code entry_id}（PLUGIN=cordis entry id，SKILL=技能目录名）。
 * 一个工作台归属某个 dsh profile，因此同一 profile 下可能有多个工作台同时引用。
 */
@Data
public class CatalogRefsVO {

    private Long id;
    private String capCode;
    private String capType;
    /** 工作台引用标识；为空表示该条目还没配置引用 id，任何工作台都不会引用它。 */
    private String entryId;
    private String name;

    /** 引用该条目的工作台数量。 */
    private int total;

    /** 被引用的工作台明细。 */
    private List<WorkspaceRef> workspaces = new ArrayList<>();

    /** 去重后的 profile 列表：强制删除时按它定位要下线的客户端。 */
    private List<String> profileCodes = new ArrayList<>();

    /**
     * 未设置白名单的工作台数量。
     *
     * <p>没有任何同类型引用行表示"不裁剪"——这类工作台没有显式引用，
     * 但默认能用全部插件/技能，删掉能力后它们同样会失去，所以单独列出来提醒管理员。
     */
    private int implicitTotal;

    private List<String> implicitWorkspaceCodes = new ArrayList<>();

    private List<String> implicitProfileCodes = new ArrayList<>();

    /** 引用该条目的 profile 配方（{@code tbl_profile_asset}，owner_type=RECIPE）数量。 */
    private int recipeTotal;

    private List<RecipeRef> recipes = new ArrayList<>();

    /** 单个引用方配方。 */
    @Data
    public static class RecipeRef {
        private Long id;
        private String recipeCode;
        private String titleZh;
        /** 配方建议的 profile 名：客户端按它建 profile，因此强制删除时要一起下线。 */
        private String suggestedProfile;
        private Integer status;
        /** 命中的包规格（{@code spec} 列原始文本）。 */
        private String bundleSpec;
    }

    /** 单个引用方工作台。 */
    @Data
    public static class WorkspaceRef {
        private Long id;
        private String workspaceCode;
        private String profileCode;
        private String titleZh;
        /** 1=上架 0=下架。下架工作台不会被客户端套用，但仍算引用。 */
        private Integer status;
        /** 命中的能力类型：PLUGIN / SKILL（{@code cap_type}）。 */
        private String refField;
    }
}



