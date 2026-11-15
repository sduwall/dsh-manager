package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 用户更新请求。
 *
 * <p>字段是否生效由权限决定：普通用户（user:update:self）只能改 displayName / email / password，
 * 传入 roleCodes / enabled 会被拒绝；具备 user:update:any 才能分配角色与启停账号。
 * 登录名 username 是 OIDC 的身份标识，任何接口都不允许修改。
 */
@Data
public class UserUpdateRequest {

    @Size(max = 128, message = "显示名长度不能超过 128")
    private String displayName;

    @Email(message = "邮箱格式不正确")
    @Size(max = 128, message = "邮箱长度不能超过 128")
    private String email;

    /** 不传或为空表示不修改口令。 */
    @Size(min = 8, max = 64, message = "密码长度需在 8~64 之间")
    private String password;

    /** 目标用户的完整角色列表（覆盖式），仅 user:update:any 可提交。 */
    private List<String> roleCodes;

    /** 启停状态，仅 user:update:any 可提交。 */
    private Boolean enabled;
}
