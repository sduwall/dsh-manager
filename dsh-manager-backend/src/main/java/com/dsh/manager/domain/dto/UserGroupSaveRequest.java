package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 新建/编辑人员分组。 */
@Data
public class UserGroupSaveRequest {

    /** 分组编码：只允许字母、数字、_ -，用于程序引用与导出。 */
    @NotBlank(message = "分组编码不能为空")
    @Pattern(regexp = "^[A-Za-z0-9_-]{2,32}$", message = "分组编码仅支持 2~32 位字母、数字、_ -")
    private String groupCode;

    @NotBlank(message = "分组名称不能为空")
    @Size(max = 64, message = "分组名称最多 64 字")
    private String groupName;

    @Size(max = 200, message = "说明最多 200 字")
    private String description;

    private Integer sortOrder;
}
