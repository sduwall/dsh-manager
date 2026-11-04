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
    private String version;
    private String name;
    private String description;
    private String author;
    private String capType;
    private String tags;
    private String cover;
    private String downloadUrl;
    private String installSpec;
    private String installMethod;
    private Integer status;
}
