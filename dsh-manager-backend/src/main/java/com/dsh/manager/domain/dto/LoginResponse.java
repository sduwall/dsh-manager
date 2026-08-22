package com.dsh.manager.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 管控台登录响应：返回后续请求使用的共享鉴权 token。
 *
 * <p>token 为固定静态值（{@code security.auth.token}），所有客户端共享一个，保持不变。
 */
@Data
@AllArgsConstructor
public class LoginResponse {

    /** 后续请求使用的鉴权 token（Authorization: Bearer） */
    private String token;
}
