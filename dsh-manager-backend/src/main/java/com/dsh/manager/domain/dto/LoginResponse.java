package com.dsh.manager.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 管控台登录响应：返回后续请求使用的共享鉴权 token。
 */
@Data
@AllArgsConstructor
public class LoginResponse {

    /** 鉴权模式（当前为 TOKEN） */
    private String mode;

    /** 后续请求使用的鉴权 token（Authorization: Bearer） */
    private String token;
}
