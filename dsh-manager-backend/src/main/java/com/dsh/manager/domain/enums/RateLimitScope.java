package com.dsh.manager.domain.enums;

import lombok.Getter;

/**
 * 限流维度（按什么维度计数）。
 *
 * <ul>
 *   <li>{@code IP}：按客户端 IP（{@code X-Forwarded-For} 首段）计数，最常用。</li>
 *   <li>{@code TOKEN}：按共享鉴权 Token 计数（防 token 泄露后整体被刷）。</li>
 *   <li>{@code CLIENT}：按上报 {@code X-Client-Id} 头计数（区分具体客户端）。</li>
 *   <li>{@code GLOBAL}：全局单一计数（所有请求共享一个窗口）。</li>
 *   <li>{@code API}：按 API 路径计数（每个接口独立限额，等价于「GLOBAL + 具体 API」）。</li>
 * </ul>
 *
 * <p>无论选择哪种维度，计数键都会额外拼接「命中的 API 路径」，因此同一维度下不同 API
 * 天然独立计数（例如对某一 CLIENT，反馈提交与版本列表可设置不同限额）。</p>
 */
@Getter
public enum RateLimitScope {

    IP("IP", "按客户端 IP 计数"),
    TOKEN("TOKEN", "按共享 Token 计数"),
    CLIENT("CLIENT", "按客户端标识(X-Client-Id)计数"),
    GLOBAL("GLOBAL", "全局单一计数"),
    API("API", "按 API 路径计数(每个接口独立限额)");

    private final String code;
    private final String label;

    RateLimitScope(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public static RateLimitScope of(String code) {
        if (code == null) {
            return IP;
        }
        for (RateLimitScope scope : values()) {
            if (scope.code.equalsIgnoreCase(code)) {
                return scope;
            }
        }
        return IP;
    }
}
