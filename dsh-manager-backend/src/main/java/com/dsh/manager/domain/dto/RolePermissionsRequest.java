package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.List;

/** 覆盖式设置某角色的权限列表。 */
@Data
public class RolePermissionsRequest {

    private List<String> permissionCodes;
}
