package com.dsh.manager.service.auth;

import java.util.function.BiConsumer;

/**
 * 上报请求的身份覆盖器：所有写入统计 / 明细表的 {@code userId} / {@code userName}
 * 一律以 OIDC access_token 解析出的 {@link OidcPrincipal} 为准，忽略请求体同名字段。
 *
 * <p>目的：客户端可能未填、填错或伪造身份，导致后续「按用户维度统计」失真。
 * 统一口径为 {@code userId = sub}（稳定标识，不随改名变化）、
 * {@code userName = displayName / preferred_username / sub}（展示名），
 * 与安装包上传 / 下载记录使用的 {@code AuthContext.stableId()} / {@code operatorName()} 同源。
 *
 * <p>调用点全部位于 {@link AuthFilter} 保护的上报路径，{@link AuthContext#current()}
 * 必定非空；返回 null 只可能出现在单元测试 / 非 HTTP 内部调用，此时保留入参原值，
 * 既不影响既有测试，也不会把 "system" 之类的假身份写进统计表。
 */
public final class IdentityOverride {

    /** 与统计表 user_id varchar(64) / user_name varchar(128) 对齐，避免严格模式下写入失败。 */
    private static final int MAX_ID_LEN = 64;
    private static final int MAX_NAME_LEN = 128;

    private IdentityOverride() {
    }

    /**
     * 用当前 token 身份覆盖请求体字段。
     *
     * @param payload        上报请求 DTO（原样返回，便于链式调用）
     * @param userIdSetter   userId 写入器
     * @param userNameSetter userName 写入器
     */
    public static <T> T apply(T payload, BiConsumer<T, String> userIdSetter,
                              BiConsumer<T, String> userNameSetter) {
        OidcPrincipal principal = AuthContext.current();
        if (principal != null) {
            userIdSetter.accept(payload, cut(principal.stableId(), MAX_ID_LEN));
            userNameSetter.accept(payload, cut(principal.operatorName(), MAX_NAME_LEN));
        }
        return payload;
    }

    private static String cut(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
