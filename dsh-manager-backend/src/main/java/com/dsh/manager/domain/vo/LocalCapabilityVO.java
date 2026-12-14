package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 本地插件/技能出参（管理列表与客户端「共享给我」共用）。 */
@Data
public class LocalCapabilityVO {

    private String capUid;

    /** PLUGIN / SKILL。 */
    private String capType;

    private String capName;

    private String capVersion;

    private String description;

    private String ownerName;

    private String ownerClientId;

    private Long sizeBytes;

    private String checksum;

    /** PRIVATE / SHARED。 */
    private String shareScope;

    private String createTime;

    /** 管理列表返回共享明细；客户端列表为空（只返回命中自己的那条原因）。 */
    private List<ShareVO> shares = new ArrayList<>();

    /** 客户端「共享给我」列表里，说明命中原因：CLIENT / USER / GROUP / ROLE。 */
    private String matchedBy;

    /** 客户端下载相对路径（仅客户端列表填充）。 */
    private String downloadPath;

    @Data
    public static class ShareVO {
        private String subjectType;
        private String subjectValue;
        private String targetType;
        private String targetCode;
    }
}
