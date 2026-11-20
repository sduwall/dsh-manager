package com.dsh.manager.domain.vo;

import com.dsh.manager.domain.entity.Workspace;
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
        v.setPluginIds(parseStringArray(e.getPluginIdsJson()));
        v.setSkills(parseStringArray(e.getSkillsJson()));
        v.setSortOrder(e.getSortOrder());
        v.setStatus(e.getStatus());
        v.setUpdateTime(e.getUpdateTime());
        return v;
    }

    /** 解析 JSON 数组字符串；非数组元素转字符串，空/非法返回空列表。 */
    static List<String> parseStringArray(String json) {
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
