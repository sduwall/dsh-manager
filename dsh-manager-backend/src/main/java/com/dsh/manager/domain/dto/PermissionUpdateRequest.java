package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 权限点编辑请求：只允许改显示名与说明。
 *
 * <p>permission_code 是代码里的权限常量契约，运行时新增/删除都会造成接口鉴权与数据不一致，
 * 因此不提供新增、删除接口；新增权限点由发版时同步 DDL + Permission 常量完成。
 */
@Data
public class PermissionUpdateRequest {

    /** 权限编码含冒号，放请求体而非路径变量，避免 URL 转义差异。 */
    @NotBlank(message = "权限编码不能为空")
    @Size(max = 64, message = "权限编码长度不能超过 64")
    private String permissionCode;

    @NotBlank(message = "权限名称不能为空")
    @Size(max = 64, message = "权限名称长度不能超过 64")
    private String permissionName;

    @Size(max = 255, message = "说明长度不能超过 255")
    private String description;
}
