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

    /**
     * 该角色直接关联的菜单编码。
     *
     * <p>只含直接关联项，不含按菜单树继承得到的子孙菜单：
     * 继承在计算可见菜单时展开，便于「取消父菜单关联即收回子菜单可见性」。
     */
    private List<String> menus = new ArrayList<>();

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;
}
