package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 自助注册请求（匿名可用，始终授予 USER 角色，不允许指定角色）。 */
@Data
public class UserRegisterRequest {

    @NotBlank(message = "登录名不能为空")
    @Size(min = 3, max = 64, message = "登录名长度需在 3~64 之间")
    @Pattern(regexp = "^[A-Za-z0-9_.-]+$", message = "登录名只能包含字母、数字、下划线、点或连字符")
    private String username;

    @NotBlank(message = "密码不能为空")
    @Size(min = 8, max = 64, message = "密码长度需在 8~64 之间")
    private String password;

    @Size(max = 128, message = "显示名长度不能超过 128")
    private String displayName;

    @Email(message = "邮箱格式不正确")
    @Size(max = 128, message = "邮箱长度不能超过 128")
    private String email;
}
