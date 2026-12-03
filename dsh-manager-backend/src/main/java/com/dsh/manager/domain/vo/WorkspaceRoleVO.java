package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 工作台本地角色视图：工作台授权编辑器的唯一角色来源。 */
@Data
public class WorkspaceRoleVO {

    private Long id;
    private Long workspaceId;
    private String sceneCode;
    private String roleCode;
    private String roleName;
    private String description;
    private List<String> memberSubs = new ArrayList<>();
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
