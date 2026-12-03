package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 通知展示对象：同一份结构同时给管控端与桌面客户端，避免两套字段口径。 */
@Data
public class NoticeVO {

    private Long id;
    private String title;
    private String content;
    private String category;
    /** 类目中文名（SYSTEM=系统公告、COMPAT=版本修正……）。 */
    private String categoryLabel;
    /** INFO / SUCCESS / WARN / ERROR。 */
    private String level;
    private String targetType;
    private String targetKey;
    private String linkPath;
    private String clientAction;
    private String bizType;
    private String bizId;
    private String publisherName;
    private LocalDateTime createTime;
    private LocalDateTime expireTime;
    /** 当前读者是否已读（个人流有效；管理列表为 null）。 */
    private Boolean read;
    /** 已读人数（管理列表用）。 */
    private Long readCount;
}
