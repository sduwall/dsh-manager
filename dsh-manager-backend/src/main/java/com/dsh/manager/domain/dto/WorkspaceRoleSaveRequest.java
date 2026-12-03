package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.List;

/** 工作台本地角色新增 / 编辑请求。角色编码创建后不变，编辑时只更新名称、说明和成员。 */
@Data
public class WorkspaceRoleSaveRequest {

    /** 工作台内唯一；大写字母开头，仅含大写字母、数字、下划线。 */
    @NotBlank(message = "角色编码不能为空")
    @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "角色编码需大写字母开头，仅含大写字母、数字、下划线")
    private String roleCode;

    @NotBlank(message = "角色名称不能为空")
    private String roleName;

    private String description;

    /** 角色成员；覆盖式更新，空列表表示清空成员。 */
    private List<String> memberSubs;
}
