package com.dsh.manager.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 管控台登录响应：返回后续请求使用的鉴权凭据。
 */
@Data
@AllArgsConstructor
public class LoginResponse {

    /** 鉴权模式（当前为 API_KEY） */
    private String mode;

    /** 后续请求使用的 API Key */
    private String apiKey;
}
