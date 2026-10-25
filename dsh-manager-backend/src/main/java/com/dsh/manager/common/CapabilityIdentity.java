package com.dsh.manager.common;

/**
 * 能力项（插件 / 技能）归类身份解析。
 *
 * <p><b>归类规则（全局唯一定义处）</b>，判定顺序如下：
 * <ol>
 *   <li>先按 {@code capName} 归组：名称不同即视为不同能力；</li>
 *   <li>名称相同再看 {@code capCode}：{@code (cap_name, cap_code)} 共同决定唯一
 *       （目录表唯一键 {@code uk_name_code}）；</li>
 *   <li>{@code capCode} 为空时用 {@code capName} 兜底作为身份码，
 *       于是「同名 + 空码」天然归并为一个能力项。</li>
 * </ol>
 *
 * <p>注意：目录表的 {@code cap_code} 列仍然非空——空码会被兜底成 {@code capName}。
 * 这样安装/调用日志表仍可用 {@code cap_code} 与目录表关联，无需改动日志表结构。
 */
public final class CapabilityIdentity {

    private CapabilityIdentity() {
    }

    /**
     * 解析目录身份码：{@code capCode} 非空则原样返回，否则用 {@code capName} 兜底。
     *
     * @param capCode 上报的能力编码（可为空）
     * @param capName 上报的能力名称（可为空）
     * @return 归一化后的身份码；两者都为空时返回 {@code null}，调用方应丢弃该条数据
     */
    public static String resolveCode(String capCode, String capName) {
        String code = trimToNull(capCode);
        if (code != null) {
            return code;
        }
        return trimToNull(capName);
    }

    /** 去除首尾空白，空串/null 统一返回 null。 */
    public static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
