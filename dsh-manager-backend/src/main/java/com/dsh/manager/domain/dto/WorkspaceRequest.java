package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.List;

/**
 * 工作台新增 / 编辑请求体（管控端）。
 *
 * <p>{@code pluginIds} 为启用的 cordis 插件 id 白名单，空列表表示不裁剪；
 * {@code skills} 为该工作台可见的技能目录名，空列表表示沿用默认技能根。
 * 两者由前端按行编辑，落库时序列化为 JSON 数组字符串。
 */
@Data
public class WorkspaceRequest {

    /** 编辑时必填；新增时留空。 */
    private Long id;

    /** 工作台唯一码，新增必填。 */
    private String workspaceCode;

    /** 归属的 dsh profile 名，新增必填。 */
    private String profileCode;

    private String titleZh;
    private String titleEn;
    private String descZh;
    private String descEn;

    /** 64x64 PNG base64；由 /icon 上传接口生成，留空表示清除图标。 */
    private String iconBase64;

    /** 兼容字段：可管理该工作台的全局角色编码；管控端 UI 不再展示，避免误选。 */
    private List<String> manageRoles;
    /** 兼容字段：可使用该工作台的全局角色编码；管控端 UI 不再展示，避免误选。 */
    private List<String> useRoles;
    /** 可管理该工作台的工作台本地角色编码（仅当前工作台有效）。 */
    private List<String> manageWorkspaceRoles;
    /** 可使用该工作台的工作台本地角色编码（仅当前工作台有效）。 */
    private List<String> useWorkspaceRoles;
    /** 可管理该工作台的用户 sub。 */
    private List<String> manageUsers;
    /** 可使用该工作台的用户 sub。 */
    private List<String> useUsers;

    /** 启用的 cordis 插件 id 白名单。 */
    private List<String> pluginIds;

    /** 该工作台可见的技能目录名。 */
    private List<String> skills;

    /**
     * 适用 dsh 版本区间（{@code *}/空=不限制），如 {@code >=0.2.2-rc.5 <0.3.0}。
     * 保存前按 {@code DshVersionRange} 解析校验，非法表达式直接拒绝。
     */
    private String dshVersionRange;

    private Integer sortOrder;

    /** 1=上架 0=下架；留空默认上架。 */
    private Integer status;
}
