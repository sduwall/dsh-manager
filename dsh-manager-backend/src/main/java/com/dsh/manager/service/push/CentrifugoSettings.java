package com.dsh.manager.service.push;

import java.util.Set;

/**
 * Centrifugo 密钥在通用配置表（tbl_dict）中的编码。
 *
 * <p>这些 key 由管控端「通用配置 → 实时推送」块维护；真实值只允许
 * {@link CentrifugoCredentialService} 与配置写入器读取，接口返回一律脱敏。
 */
public final class CentrifugoSettings {

    public static final String BLOCK = "实时推送";

    /** 服务端调用 Centrifugo HTTP API 用的 key。 */
    public static final String API_KEY = "centrifugoApiKey";
    /** 签发客户端连接 JWT 的当前 HMAC secret。 */
    public static final String HMAC_SECRET = "centrifugoHmacSecret";
    /** 轮换期间仍然接受验签的旧 HMAC secret；留空表示由写入器自动带入上一把密钥。 */
    public static final String HMAC_PREVIOUS_SECRET = "centrifugoHmacPreviousSecret";
    /** 旧 HMAC secret 的失效时间（Unix 秒）；留空或 0 表示由写入器按重叠期自动计算。 */
    public static final String HMAC_PREVIOUS_VALID_UNTIL = "centrifugoHmacPreviousValidUntil";

    /** 需要脱敏展示、且禁止短值的密钥项。 */
    public static final Set<String> SECRET_KEYS = Set.of(
            API_KEY, HMAC_SECRET, HMAC_PREVIOUS_SECRET);

    /** 启动自愈需要补齐的全部配置项。 */
    public static final Set<String> ALL_KEYS = Set.of(
            API_KEY, HMAC_SECRET, HMAC_PREVIOUS_SECRET, HMAC_PREVIOUS_VALID_UNTIL);

    private CentrifugoSettings() {
    }
}
