package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 角色展示对象（含该角色已分配的权限与用户数）。 */
@Data
public class RoleVO {

    private String roleCode;

    private String roleName;

    private String description;

    /** 内置角色不允许删除。 */
    private Boolean builtin;

    private Long userCount;

    private List<String> permissions = new ArrayList<>();

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;
}
