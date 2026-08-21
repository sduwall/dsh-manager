package com.dsh.manager.common;

import java.util.regex.Pattern;

/**
 * MAC 地址校验工具。
 *
 * <p>客户端以 MAC 地址作为 clientId（硬件唯一标识），支持三种格式：
 * <ul>
 *   <li>{@code AA:BB:CC:DD:EE:FF}（冒号分隔）</li>
 *   <li>{@code AA-BB-CC-DD-EE-FF}（连字符分隔）</li>
 *   <li>{@code AABBCCDDEEFF}（无分隔，12 位十六进制）</li>
 * </ul>
 * 入库统一保留原始格式，由唯一索引 {@code uk_client_login} 保证硬件 ID 唯一。
 */
public final class MacUtils {

    private static final Pattern MAC_WITH_SEPARATOR = Pattern.compile("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$");
    private static final Pattern MAC_WITHOUT_SEPARATOR = Pattern.compile("^[0-9A-Fa-f]{12}$");

    private MacUtils() {
    }

    /** 是否为合法 MAC 地址。 */
    public static boolean isValid(String mac) {
        if (mac == null || mac.isBlank()) {
            return false;
        }
        return MAC_WITH_SEPARATOR.matcher(mac).matches() || MAC_WITHOUT_SEPARATOR.matcher(mac).matches();
    }
}
