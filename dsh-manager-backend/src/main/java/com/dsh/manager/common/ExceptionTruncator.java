package com.dsh.manager.common;

import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;

/**
 * 异常信息截断工具。
 *
 * <p>exceptionInfo 单条上限 8KB，超出截断并记录告警日志（需求 5.5 第 7 条）。
 */
@Slf4j
public final class ExceptionTruncator {

    /** 单条异常信息上限 8KB。 */
    public static final int MAX_BYTES = 8 * 1024;

    private ExceptionTruncator() {}

    /**
     * 按 UTF-8 字节截断，超出追加 "..." 并 WARN。
     *
     * @param info 原始异常信息
     * @return 截断后的信息（可能为 null）
     */
    public static String truncate(String info) {
        if (info == null) {
            return null;
        }
        byte[] bytes = info.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= MAX_BYTES) {
            return info;
        }
        // 按字节截断，避免截断 UTF-8 多字节字符
        int end = MAX_BYTES - 3;
        // 回退到完整字符边界
        while (end > 0 && (bytes[end] & 0xC0) == 0x80) {
            end--;
        }
        String truncated = new String(bytes, 0, end, StandardCharsets.UTF_8) + "...";
        log.warn("[ExceptionTruncator] 异常信息超过 8KB，已截断: 原始 {} 字节 → 截断后 {} 字节", bytes.length, truncated.getBytes(StandardCharsets.UTF_8).length);
        return truncated;
    }
}
