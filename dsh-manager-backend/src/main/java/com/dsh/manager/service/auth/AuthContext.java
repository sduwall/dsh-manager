package com.dsh.manager.service.auth;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 鉴权上下文，鉴权成功后存入请求属性，供业务侧获取当前客户端身份。
 */
@Data
@AllArgsConstructor
public class AuthContext {

    /** 客户端标识（由 API Key/Token 反查得到）。 */
    private String clientId;

    /** 租户 ID（TOKEN 模式二期携带，API_KEY 模式可为 null）。 */
    private String tenantId;
}
