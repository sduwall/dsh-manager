package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.service.config.GeneralSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 匿名放行路径清单：<b>运行时唯一来源是通用配置表 tbl_dict</b>，改配置即时生效、无需重启。
 *
 * <p>配置项 {@code authPermitAllPaths}（块「鉴权与安全」）的值是以逗号 / 分号 / 换行分隔的
 * Ant 风格路径清单，例如：
 * <pre>
 *   /api/v1/auth/register,/actuator/health,/public/**
 * </pre>
 * 空字符串表示「零豁免，所有接口都必须鉴权」。
 *
 * <p><b>实时生效链路</b>：管理端 PATCH /api/v1/admin/general-config 保存后，
 * {@link GeneralSettingService} 在提交事务内自增版本并写 tbl_dict_his，提交后立即刷新本节点、
 * 再通过 Redis Pub/Sub 广播版本号唤醒其它节点；未启用 Redis 时由 15s 版本探测兜底。
 * 本类每次请求只做一次 {@code volatile Map.get()}（快照不可变、O(1)、无 DB/远程调用），
 * 并按「原始字符串」缓存解析结果，配置未变时零分配。
 *
 * <p><b>缺行自愈</b>：{@link GeneralSettingService} 启动时若发现配置表没有这一行（存量库未跑
 * 增量脚本），会用 {@link #DEFAULT_VALUE} 幂等补种并自增版本，让管控台「通用配置 → 鉴权与安全」
 * 始终能看到、能编辑这一项；已有行（含运营改过的值）一律不覆盖。
 *
 * <p><b>降级</b>：配置表整表不可用（表未建、DB 宕机、本地快照过期）时，回退到启动配置
 * {@code security.auth.permit-all-paths}；该启动项默认留空，即冷启动也是零豁免的安全默认。
 * 这样「配置表优先」与「DB 故障时不会意外放行」两者都成立。
 *
 * <p><b>安全约束</b>：保存时由 {@link #validate(String)} 拒绝全局通配（{@code /**}、{@code /*}）、
 * 非根路径开头、空白字符、{@code ?} / {@code #} / 路径穿越片段；运行期若有人绕过管理端
 * 直接改库写入非法值，{@link #parse(String)} 只会忽略该条并告警，绝不会降级为「全部放行」。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthPermitPaths {

    /** tbl_dict.dict_type_code，也是管理端提交时使用的字段名。 */
    public static final String SETTING_KEY = "authPermitAllPaths";

    /** 配置行所属块名（tbl_dict.dict_type_name），管控端「通用配置」按此分组。 */
    public static final String SETTING_BLOCK = "鉴权与安全";

    /** 存量库缺行时启动自动补种的默认值：只放行匿名自助注册。 */
    public static final String DEFAULT_VALUE = "/api/v1/auth/register";

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final Pattern SEPARATOR = Pattern.compile("[,;\\r\\n]");

    private final GeneralSettingService generalSettingService;
    private final SecurityAuthProperties securityAuthProperties;

    /** 缓存键是配置原始串；配置表刷新后下次请求自动重建，无需任何通知回调。 */
    private volatile String cachedRaw;
    private volatile List<String> cachedPatterns = List.of();

    /** 返回 true = 跳过鉴权；false = 必须校验 Bearer token。 */
    public boolean isPermitted(String uri) {
        if (uri == null) {
            return false;
        }
        String raw = generalSettingService.getValue(SETTING_KEY);
        if (raw == null) {
            raw = String.join(",", securityAuthProperties.getPermitAllPaths());
        }
        for (String pattern : patternsFor(raw)) {
            if (PATH_MATCHER.match(pattern, uri)) {
                return true;
            }
        }
        return false;
    }

    private List<String> patternsFor(String raw) {
        if (!Objects.equals(raw, cachedRaw)) {
            synchronized (this) {
                if (!Objects.equals(raw, cachedRaw)) {
                    List<String> next = parse(raw);
                    cachedPatterns = next;
                    cachedRaw = raw;
                    log.info("[AuthPermitPaths] 放行清单已生效（{} 条）: {}", next.size(), raw);
                }
            }
        }
        return cachedPatterns;
    }

    /** 解析配置值；非法片段忽略并告警（运行期兜底，绝不因此放行全部请求）。 */
    public static List<String> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String segment : SEPARATOR.split(raw)) {
            String pattern = segment.trim();
            if (pattern.isEmpty()) {
                continue;
            }
            if (!isValid(pattern)) {
                log.warn("[AuthPermitPaths] 忽略非法放行路径配置: {}", pattern);
                continue;
            }
            out.add(pattern);
        }
        return List.copyOf(out);
    }

    /** 保存配置前的严格校验：任何非法片段都直接拒绝本次保存。 */
    public static void validate(String raw) {
        if (raw == null || raw.isBlank()) {
            return; // 允许清空 = 零豁免
        }
        for (String segment : SEPARATOR.split(raw)) {
            String pattern = segment.trim();
            if (pattern.isEmpty()) {
                continue;
            }
            if (!isValid(pattern)) {
                throw new IllegalArgumentException("非法放行路径: " + pattern
                        + "（需以 / 开头、不含空格/问号/../、且不能是 /** 这类全局通配）");
            }
        }
    }

    /** 静态匹配，便于单测与 {@link #isPermitted(String)} 共用同一套语义。 */
    public static boolean matches(String raw, String uri) {
        if (uri == null) {
            return false;
        }
        for (String pattern : parse(raw)) {
            if (PATH_MATCHER.match(pattern, uri)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isValid(String pattern) {
        if (!pattern.startsWith("/") || pattern.contains("..")
                || pattern.contains("?") || pattern.contains("#")) {
            return false;
        }
        for (int i = 0; i < pattern.length(); i++) {
            if (Character.isWhitespace(pattern.charAt(i))) {
                return false;
            }
        }
        // 去掉斜杠与星号后为空 => /**、/*、/ 之类会放行所有请求，必须拒绝
        String bare = pattern.replace("/", "").replace("*", "");
        return !bare.isEmpty();
    }
}
