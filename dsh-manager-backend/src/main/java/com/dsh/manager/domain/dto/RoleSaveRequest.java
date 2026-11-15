package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 新增/编辑角色请求。roleCode 创建后不可修改。 */
@Data
public class RoleSaveRequest {

    /** 新增时必填；编辑时以路径参数为准，忽略本字段。 */
    @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "角色编码需为大写字母开头，仅含大写字母、数字、下划线")
    @Size(max = 64, message = "角色编码长度不能超过 64")
    private String roleCode;

    @NotBlank(message = "角色名称不能为空")
    @Size(max = 64, message = "角色名称长度不能超过 64")
    private String roleName;

    @Size(max = 255, message = "说明长度不能超过 255")
    private String description;
}
