package com.dsh.oidc.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OIDC 令牌/会话时长的运行时配置。
 *
 * <p>取值优先级：通用配置表 {@code tbl_dict}（控制台「通用配置 → 鉴权与安全」可改）
 * ＞ {@code application.yml} 的 {@code dsh.oidc.*-ttl} 默认值。DB 缺行、值非法或
 * 表暂不可用（例如 IdP 先于管控端初始化）时，回退 yml 默认值，保证登录链路不被
 * 错误配置打断。
 *
 * <p>刷新方式：
 * <ul>
 *   <li>定时轮询 {@code tbl_dict}（默认 10s，{@code dsh.oidc.ttl-refresh-interval-ms}），
 *       作为 Redis 消息丢失、Redis 未启用时的兜底；</li>
 *   <li>若启用 {@code dsh.oidc.redis.enabled=true}，订阅管控端发布的
 *       {@code dsh:general-setting:refresh} 频道，收到变更立即刷新（见
 *       {@link OidcTtlRedisConfig}）。</li>
 * </ul>
 *
 * <p>注意：TTL 只影响<b>新签发</b>的 code/access/id/refresh 与新会话；已签发令牌的
 * exp、已落库的 refresh token / 会话到期时间不会被追溯修改。
 */
@Component
public class OidcTtlProvider {

    private static final Logger log = LoggerFactory.getLogger(OidcTtlProvider.class);

    public static final String ACCESS_TOKEN = "oidcAccessTokenTtl";
    public static final String ID_TOKEN = "oidcIdTokenTtl";
    public static final String REFRESH_TOKEN = "oidcRefreshTokenTtl";
    public static final String CODE = "oidcCodeTtl";
    public static final String SESSION = "oidcSessionTtl";

    /** 单个时长的合法范围（秒），防止误填 0/负数/超大值导致无法登录或令牌长期有效。 */
    private record Spec(String key, long fallback, long min, long max) {}

    private final JdbcTemplate jdbc;
    private final OidcProperties properties;
    private final Map<String, Spec> specs = new LinkedHashMap<>();

    /** 当前生效值；构造时先用 yml 默认填充，避免定时任务首次执行前读到空值。 */
    private volatile Map<String, Long> values = new LinkedHashMap<>();

    /** DB 异常告警节流：表不存在/DB 不可用时不每 10s 刷一条错误日志。 */
    private volatile long lastDbErrorWarnAt = 0L;

    public OidcTtlProvider(JdbcTemplate jdbc, OidcProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
        specs.put(ACCESS_TOKEN, new Spec(ACCESS_TOKEN, properties.getAccessTokenTtl(), 60, 86_400));
        specs.put(ID_TOKEN, new Spec(ID_TOKEN, properties.getIdTokenTtl(), 60, 86_400));
        specs.put(REFRESH_TOKEN, new Spec(REFRESH_TOKEN, properties.getRefreshTokenTtl(), 3_600, 31_536_000));
        specs.put(CODE, new Spec(CODE, properties.getCodeTtl(), 30, 3_600));
        specs.put(SESSION, new Spec(SESSION, properties.getSessionTtl(), 300, 604_800));
        Map<String, Long> initial = new LinkedHashMap<>();
        for (Spec s : specs.values()) {
            initial.put(s.key(), s.fallback());
        }
        this.values = Map.copyOf(initial);
    }

    @PostConstruct
    public void init() {
        refresh();
    }

    /** 定时兜底刷新；Redis 订阅收到通知时也会调用本方法。 */
    @Scheduled(fixedDelayString = "${dsh.oidc.ttl-refresh-interval-ms:10000}")
    public void refresh() {
        Map<String, String> dbValues = loadFromDb();
        Map<String, Long> next = new LinkedHashMap<>();
        for (Spec s : specs.values()) {
            next.put(s.key(), parseSeconds(dbValues.get(s.key()), s));
        }
        this.values = Map.copyOf(next);
    }

    public long getAccessTokenTtl() {
        return values.getOrDefault(ACCESS_TOKEN, properties.getAccessTokenTtl());
    }

    public long getIdTokenTtl() {
        return values.getOrDefault(ID_TOKEN, properties.getIdTokenTtl());
    }

    public long getRefreshTokenTtl() {
        return values.getOrDefault(REFRESH_TOKEN, properties.getRefreshTokenTtl());
    }

    public long getCodeTtl() {
        return values.getOrDefault(CODE, properties.getCodeTtl());
    }

    public long getSessionTtl() {
        return values.getOrDefault(SESSION, properties.getSessionTtl());
    }

    private Map<String, String> loadFromDb() {
        // 单测可传 null：不查库，全部使用 yml 默认值。
        if (jdbc == null) {
            return Map.of();
        }
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT dict_type_code, dict_value FROM tbl_dict "
                            + "WHERE deleted = 0 AND dict_type_code IN (?, ?, ?, ?, ?)",
                    ACCESS_TOKEN, ID_TOKEN, REFRESH_TOKEN, CODE, SESSION);
            Map<String, String> result = new LinkedHashMap<>();
            for (Map<String, Object> row : rows) {
                Object code = row.get("dict_type_code");
                Object value = row.get("dict_value");
                if (code != null && value != null) {
                    result.put(code.toString(), value.toString());
                }
            }
            return result;
        } catch (Exception e) {
            // 常见于 IdP 先于管控端初始化、tbl_dict 尚未创建。降级 yml，节流告警。
            long now = System.currentTimeMillis();
            if (now - lastDbErrorWarnAt > 60_000L) {
                lastDbErrorWarnAt = now;
                log.warn("[OidcTtl] 读取 tbl_dict 失败，本次回退 application.yml 默认 TTL：{}", e.getMessage());
            }
            return Map.of();
        }
    }

    /** 解析 DB 原始值；空/非数字/越界均回退该配置的 yml 默认值。包可见便于单测。 */
    static long parseSeconds(String raw, Spec spec) {
        if (raw == null || raw.isBlank()) {
            return spec.fallback();
        }
        try {
            long v = Long.parseLong(raw.trim());
            if (v < spec.min() || v > spec.max()) {
                log.warn("[OidcTtl] {}={} 超出允许范围 [{}, {}]，回退默认 {}",
                        spec.key(), v, spec.min(), spec.max(), spec.fallback());
                return spec.fallback();
            }
            return v;
        } catch (NumberFormatException e) {
            log.warn("[OidcTtl] {} 不是合法整数（{}），回退默认 {}",
                    spec.key(), raw, spec.fallback());
            return spec.fallback();
        }
    }
}
