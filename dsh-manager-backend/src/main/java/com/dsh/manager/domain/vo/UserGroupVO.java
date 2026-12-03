package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 人员分组列表/详情展示对象。 */
@Data
public class UserGroupVO {

    private Long id;

    private String groupCode;

    private String groupName;

    private String description;

    private Integer sortOrder;

    /** 组内人数（列表一次聚合查出）。 */
    private Long memberCount;

    private LocalDateTime createTime;
}
