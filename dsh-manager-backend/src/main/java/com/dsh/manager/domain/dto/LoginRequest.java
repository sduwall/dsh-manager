package com.dsh.manager.domain.dto;

import lombok.Data;

/**
 * 管控台登录请求（用户名 + 密码）。
 */
@Data
public class LoginRequest {

    /** 用户名（默认 admin） */
    private String username;

    /** 密码（默认 Admin2026） */
    private String password;
}
