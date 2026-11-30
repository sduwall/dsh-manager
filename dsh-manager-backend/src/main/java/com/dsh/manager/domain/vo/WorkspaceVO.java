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
 * <p>字段命名即 JSON 输出名。{@code pluginIds} / {@code skills} 由库中对应的
 * {@code *_json} 列解析而来；解析失败时降级为空列表，避免一条坏数据打挂整个列表。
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
    /** 可管理角色 / 用户（sub）。管理授权隐含使用授权。 */
    private List<String> manageRoles = new ArrayList<>();
    private List<String> useRoles = new ArrayList<>();
    private List<String> manageUsers = new ArrayList<>();
    private List<String> useUsers = new ArrayList<>();
    /** 当前调用方对该工作台的有效权限；客户端列表恒为 canUse=true。 */
    private Boolean canManage = false;
    private Boolean canUse = false;
    /** 启用的 cordis 插件 id 白名单；空列表表示不裁剪。 */
    private List<String> pluginIds = new ArrayList<>();
    /** 该工作台可见的技能目录名；空列表表示沿用默认技能根。 */
    private List<String> skills = new ArrayList<>();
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
        v.setPluginIds(parseStringArray(e.getPluginIdsJson()));
        v.setSkills(parseStringArray(e.getSkillsJson()));
        v.setSortOrder(e.getSortOrder());
        v.setStatus(e.getStatus());
        v.setUpdateTime(e.getUpdateTime());
        return v;
    }

    /**
     * 用工作台的授权行回填 4 组主体列表（管控端编辑回显用）。
     * 重复主体去重；角色编码与用户 sub 分开，互不串组。
     */
    public void applyGrants(List<WorkspaceGrant> grants) {
        manageRoles = new ArrayList<>();
        useRoles = new ArrayList<>();
        manageUsers = new ArrayList<>();
        useUsers = new ArrayList<>();
        if (grants == null) {
            return;
        }
        for (WorkspaceGrant g : grants) {
            boolean role = WorkspaceGrant.TYPE_ROLE.equals(g.getPrincipalType());
            boolean manage = WorkspaceGrant.PERM_MANAGE.equals(g.getPermission());
            List<String> target = role
                    ? (manage ? manageRoles : useRoles)
                    : (manage ? manageUsers : useUsers);
            if (g.getPrincipalId() != null && !target.contains(g.getPrincipalId())) {
                target.add(g.getPrincipalId());
            }
        }
    }

    /** 解析 JSON 数组字符串；非数组元素转字符串，空/非法返回空列表。 */
    public static List<String> parseStringArray(String json) {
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
