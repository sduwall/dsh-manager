package com.dsh.manager.service.config;

import java.util.List;

/**
 * OIDC 令牌/会话时长的通用配置项定义。
 *
 * <p>这些值写入 {@code tbl_dict}（块「鉴权与安全」），由独立的 dsh-oidc-sso 进程
 * 运行时读取（DB 优先、application.yml 兜底）。本类只负责管控端的种子、范围校验，
 * 与 IdP 侧 {@code OidcTtlProvider} 的 key/默认/范围保持一致。
 *
 * <p>单位均为秒。范围用于拦截误填 0、负数或超大值，避免无法登录或令牌长期有效。
 */
public final class OidcTtlSettings {

    public static final String BLOCK = "鉴权与安全";

    public static final String ACCESS_TOKEN = "oidcAccessTokenTtl";
    public static final String ID_TOKEN = "oidcIdTokenTtl";
    public static final String REFRESH_TOKEN = "oidcRefreshTokenTtl";
    public static final String CODE = "oidcCodeTtl";
    public static final String SESSION = "oidcSessionTtl";

    /** 单个配置项的元数据：code、默认值、允许的最小/最大秒数。 */
    public record Spec(String code, String defaultValue, long min, long max) {}

    public static final List<Spec> ALL = List.of(
            new Spec(ACCESS_TOKEN, "3600", 60, 86_400),
            new Spec(ID_TOKEN, "3600", 60, 86_400),
            new Spec(REFRESH_TOKEN, "2592000", 3_600, 31_536_000),
            new Spec(CODE, "300", 30, 3_600),
            new Spec(SESSION, "43200", 300, 604_800));

    private OidcTtlSettings() {}

    public static Spec byCode(String code) {
        if (code == null) {
            return null;
        }
        for (Spec spec : ALL) {
            if (spec.code().equals(code)) {
                return spec;
            }
        }
        return null;
    }
}
