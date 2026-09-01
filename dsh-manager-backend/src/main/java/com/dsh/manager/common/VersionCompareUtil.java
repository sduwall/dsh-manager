package com.dsh.manager.common;

import java.util.regex.Pattern;

/**
 * 版本号比较工具（semver 简化版，兼容 {@code v} 前缀与预发布后缀）。
 *
 * <p>用于【版本情况】"最新版本"判定：不把 latest 落库，而是在查询时按
 * {@code 版本号倒序 → 发布时间倒序} 排序取第一条，保证集群多实例下无状态、
 * 无中间态（详见设计文档 §7.2）。
 *
 * <p>规则：
 * <ul>
 *   <li>忽略前导 {@code v}，按 {@code .} 拆分为数字段逐段比较，缺失段按 0 处理</li>
 *   <li>数字段相同则比较预发布后缀：无后缀 &gt; 有后缀（正式版高于预发布）</li>
 *   <li>格式非法（含非数字段）按字典序兜底比较，不抛异常</li>
 * </ul>
 */
public final class VersionCompareUtil {

    /**
     * 合法版本号：{@code v?x[.y[.z[.w]]][-预发布后缀]}。
     *
     * <p>预发布后缀只允许 {@code -} 作为分隔符（如 {@code 1.0.0-beta.1}）。
     * 若把 {@code .} 也当作分隔符，{@code 1.0.x} 会被误判为合法（尾部 {@code .x} 被当成后缀）。
     */
    private static final Pattern VERSION_PATTERN =
            Pattern.compile("^v?\\d+(\\.\\d+){0,3}(-[0-9A-Za-z.-]+)?$");

    private VersionCompareUtil() {}

    /** 版本号是否合法（{@code x.y.z} 形式）。 */
    public static boolean isValid(String version) {
        return version != null && VERSION_PATTERN.matcher(version.trim()).matches();
    }

    /** 归一化：去空格、去前导 v、转小写。 */
    public static String normalize(String version) {
        if (version == null) {
            return "";
        }
        String v = version.trim().toLowerCase();
        return v.startsWith("v") ? v.substring(1) : v;
    }

    /**
     * 比较两个版本号。
     *
     * @param a 版本 A
     * @param b 版本 B
     * @return 负数表示 a &lt; b，0 表示相等，正数表示 a &gt; b
     */
    public static int compare(String a, String b) {
        String na = normalize(a);
        String nb = normalize(b);
        if (na.equals(nb)) {
            return 0;
        }

        String[] coreA = core(na).split("\\.");
        String[] coreB = core(nb).split("\\.");
        int len = Math.max(coreA.length, coreB.length);
        for (int i = 0; i < len; i++) {
            long x = segment(coreA, i);
            long y = segment(coreB, i);
            if (x != y) {
                return Long.compare(x, y);
            }
        }

        // 数字段完全一致：无后缀（正式版）> 有后缀（预发布）
        String sa = suffix(na);
        String sb = suffix(nb);
        if (sa.isEmpty() && sb.isEmpty()) {
            return 0;
        }
        if (sa.isEmpty()) {
            return 1;
        }
        if (sb.isEmpty()) {
            return -1;
        }
        return sa.compareTo(sb);
    }

    /** 取数字主体（去掉预发布后缀）。 */
    private static String core(String normalized) {
        int idx = normalized.indexOf('-');
        return idx < 0 ? normalized : normalized.substring(0, idx);
    }

    /** 取预发布后缀（无则空串）。 */
    private static String suffix(String normalized) {
        int idx = normalized.indexOf('-');
        return idx < 0 ? "" : normalized.substring(idx + 1);
    }

    /** 取第 i 段数值，缺失或非数字按 0 处理。 */
    private static long segment(String[] parts, int i) {
        if (i >= parts.length) {
            return 0;
        }
        try {
            return Long.parseLong(parts[i]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
