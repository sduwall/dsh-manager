package com.dsh.manager.domain.vo;

import com.dsh.manager.domain.entity.CatalogEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 市场目录项视图（列表与详情共用）。字段命名即 JSON 输出名（camelCase）。
 */
@Data
public class CatalogVO {

    private Long id;
    private String capCode;
    /** 工作台引用标识：PLUGIN=cordis entry id，SKILL=技能目录名；空=未关联。 */
    private String entryId;
    private String name;
    private String description;
    private String capType;
    private String version;
    private String author;
    private String downloadUrl;
    /** 真正可安装的 pnpm 依赖规格；为空表示暂不可一键安装。 */
    private String installSpec;
    private String installMethod;
    private String tags;
    private String cover;
    /** 访问条件 JSON（{@code AccessRule}）；空=不限制。仅管理列表下发，市场端置空。 */
    private String accessRule;
    private Integer status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;

    public static CatalogVO from(CatalogEntity e) {
        if (e == null) {
            return null;
        }
        CatalogVO v = new CatalogVO();
        v.setId(e.getId());
        v.setCapCode(e.getCapCode());
        v.setEntryId(e.getEntryId());
        v.setName(e.getName());
        v.setDescription(e.getDescription());
        v.setCapType(e.getCapType());
        v.setVersion(e.getVersion());
        v.setAuthor(e.getAuthor());
        v.setDownloadUrl(e.getDownloadUrl());
        v.setInstallSpec(e.getInstallSpec());
        v.setInstallMethod(e.getInstallMethod());
        v.setTags(e.getTags());
        v.setCover(e.getCover());
        v.setAccessRule(e.getAccessRule());
        v.setStatus(e.getStatus());
        v.setUpdateTime(e.getUpdateTime());
        return v;
    }
}
