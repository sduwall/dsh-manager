package com.dsh.manager.domain.enums;

/**
 * 鉴权方式。
 *
 * <p>API_KEY：一期，请求头 X-Api-Key；
 * TOKEN：二期，请求头 Authorization: Bearer &lt;token&gt;。两种均实现可配置切换。
 */
public enum AuthMode {
    /** API Key 鉴权（一期） */
    API_KEY,
    /** Token 鉴权（二期） */
    TOKEN
}
