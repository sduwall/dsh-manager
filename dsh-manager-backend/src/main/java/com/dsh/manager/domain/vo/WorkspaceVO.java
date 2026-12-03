package com.dsh.manager.domain.vo;

import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 工作台目录条目视图（客户端拉取与管理端列表共用）。
 *
 * <p>字段命名即 JSON 输出名。{@code pluginIds} / {@code skills} 由
 * {@code tbl_profile_asset} 的引用行回填（{@link #applyAssets(List)}）；
 */
@Data
public class WorkspaceVO {

    private Long id;
    private String workspaceCode;
    /** 归属的 dsh profile 名。 */
    private String profileCode;
    private String titleZh;
    private String titleEn;
    private String descZh;
    private String descEn;
    /** 64x64 PNG base64；空表示未配置图标。前端展示时自行拼 data URL 前缀。 */
    private String iconBase64;
    /** 兼容字段：全局角色授权；管控端 UI 不再展示，避免误选。 */
    private List<String> manageRoles = new ArrayList<>();
    private List<String> useRoles = new ArrayList<>();
    /** 工作台本地角色授权（仅当前工作台有效），管控端下拉只展示这些角色。 */
    private List<String> manageWorkspaceRoles = new ArrayList<>();
    private List<String> useWorkspaceRoles = new ArrayList<>();
    private List<String> manageUsers = new ArrayList<>();
    private List<String> useUsers = new ArrayList<>();
    /** 当前调用方对该工作台的有效权限；客户端列表恒为 canUse=true。 */
    private Boolean canManage = false;
    private Boolean canUse = false;
    /** 启用的 cordis 插件 id 白名单；空列表表示不裁剪。 */
    private List<String> pluginIds = new ArrayList<>();
    /** 该工作台可见的技能目录名；空列表表示沿用默认技能根。 */
    private List<String> skills = new ArrayList<>();
    /** 适用 dsh 版本区间（{@code *}=不限制）；配置时用它和各插件/技能的区间做兼容预检。 */
    private String dshVersionRange;
    private Integer sortOrder;
    private Integer status;
    private LocalDateTime updateTime;

    public static WorkspaceVO from(Workspace e) {
        if (e == null) {
            return null;
        }
        WorkspaceVO v = new WorkspaceVO();
        v.setId(e.getId());
        v.setWorkspaceCode(e.getWorkspaceCode());
        v.setProfileCode(e.getProfileCode());
        v.setTitleZh(e.getTitleZh());
        v.setTitleEn(e.getTitleEn());
        v.setDescZh(e.getDescZh());
        v.setDescEn(e.getDescEn());
        v.setIconBase64(e.getIconBase64());
        v.setDshVersionRange(e.getDshVersionRange());
        v.setSortOrder(e.getSortOrder());
        v.setStatus(e.getStatus());
        v.setUpdateTime(e.getUpdateTime());
        return v;
    }

    /**
     * 用工作台的授权行回填 6 组主体列表（管控端编辑回显用）。
     * 全局角色、工作台本地角色、用户 sub 三组分开，管理/使用也分开，互不串组。
     */
    public void applyGrants(List<WorkspaceGrant> grants) {
        manageRoles = new ArrayList<>();
        useRoles = new ArrayList<>();
        manageWorkspaceRoles = new ArrayList<>();
        useWorkspaceRoles = new ArrayList<>();
        manageUsers = new ArrayList<>();
        useUsers = new ArrayList<>();
        if (grants == null) {
            return;
        }
        for (WorkspaceGrant g : grants) {
            if (g == null || g.getPrincipalId() == null) {
                continue;
            }
            boolean manage = WorkspaceGrant.PERM_MANAGE.equals(g.getPermission());
            String type = g.getPrincipalType();
            List<String> target;
            if (WorkspaceGrant.TYPE_WORKSPACE_ROLE.equals(type)) {
                target = manage ? manageWorkspaceRoles : useWorkspaceRoles;
            } else if (WorkspaceGrant.TYPE_ROLE.equals(type)) {
                target = manage ? manageRoles : useRoles;
            } else {
                target = manage ? manageUsers : useUsers;
            }
            if (!target.contains(g.getPrincipalId())) {
                target.add(g.getPrincipalId());
            }
        }
    }

    /**
     * 用引用行回填插件白名单与技能集。
     *
     * <p>按 {@code cap_type} 分流、按写入顺序（sort_order）排列，所以客户端拿到的
     * 仍是原来的 {@code pluginIds} / {@code skills} 两个数组，契约不变。
     * 无引用行（null）时保持空列表语义：不裁剪 / 沿用默认技能根。
     */
    public void applyAssets(List<com.dsh.manager.domain.entity.ProfileAsset> assets) {
        pluginIds = new ArrayList<>();
        skills = new ArrayList<>();
        if (assets == null) {
            return;
        }
        for (com.dsh.manager.domain.entity.ProfileAsset a : assets) {
            if (a == null || a.getSpec() == null || a.getSpec().isBlank()) {
                continue;
            }
            if (com.dsh.manager.domain.entity.ProfileAsset.CAP_SKILL.equals(a.getCapType())) {
                if (!skills.contains(a.getSpec())) {
                    skills.add(a.getSpec());
                }
            } else if (com.dsh.manager.domain.entity.ProfileAsset.CAP_PLUGIN.equals(a.getCapType())) {
                if (!pluginIds.contains(a.getSpec())) {
                    pluginIds.add(a.getSpec());
                }
            }
        }
    }
}
