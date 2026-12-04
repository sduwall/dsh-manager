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
    /** 发布时目标账号数；ALL 恒为 0，前端按 targetType 显示「全员」。 */
    private Integer pushUserCount;
    /** 发布时目标设备数。 */
    private Integer pushClientCount;
    private String linkPath;
    private String clientAction;
    private String bizType;
    private String bizId;
    private String publisherName;
    private LocalDateTime createTime;
    private LocalDateTime expireTime;
    /** 当前读者是否已读（个人流有效；管理列表为 null）。 */
    private Boolean read;
    /** 已读总数（管理列表用）：管控端人数 + 客户端台数。 */
    private Long readCount;

    /** 已读的管控端账号数（按 OIDC sub 去重）。 */
    private Long readCountConsole;

    /** 已读的桌面客户端台数（按 clientId 去重；同一人两台机器算两台）。 */
    private Long readCountClient;
}
