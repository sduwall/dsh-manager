package com.dsh.manager.domain.dto;

import lombok.Data;

/**
 * 更新插件目录元数据请求（管理端「编辑信息」）。仅覆盖非空字段。
 * 文件覆盖请走 {@code POST /api/v1/plugin/upload}（同 capCode+version 会覆盖包文件）。
 */
@Data
public class PluginInfoRequest {

    /** 目录条目 id（与 capCode+version 二选一定位）。 */
    private Long id;

    private String capCode;
    /** 工作台引用标识（PLUGIN=cordis entry id，SKILL=技能目录名）。 */
    private String entryId;
    private String version;
    private String name;
    private String description;
    private String author;
    private String capType;
    private String tags;
    private String cover;
    /** 访问条件 JSON（{@code AccessRule}）；空串=清除条件（不限制），null=不改动。 */
    private String accessRule;
    private String downloadUrl;
    private String installSpec;
    private String installMethod;
    /** 该条目要求的 dsh 版本区间（{@code *}/空=不限制），如 {@code >=0.2.2-rc.5 <0.3.0}。 */
    private String dshVersionRange;
    private Integer status;
}
