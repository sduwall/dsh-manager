package com.dsh.manager.common;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;

/**
 * 宽松的时间文本解析工具。
 *
 * <p>同时接受空格分隔与 ISO 的 {@code T} 分隔两种写法，秒后的小数部分（毫秒/微秒）可选：
 * <ul>
 *   <li>{@code 2026-08-19 10:10:01}</li>
 *   <li>{@code 2026-08-19T10:10:01}</li>
 *   <li>{@code 2026-08-19 10:10:01.123} / {@code 2026-08-19T10:10:01.123456}</li>
 * </ul>
 */
public final class LenientLocalDateTimeParser {

    /** 空格分隔：yyyy-MM-dd HH:mm:ss[.SSSSSSSSS] */
    private static final DateTimeFormatter SPACE_FORMATTER = new DateTimeFormatterBuilder()
            .appendPattern("yyyy-MM-dd HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .toFormatter();

    /** T 分隔：yyyy-MM-dd'T'HH:mm:ss[.SSSSSSSSS] */
    private static final DateTimeFormatter ISO_FORMATTER = new DateTimeFormatterBuilder()
            .appendPattern("yyyy-MM-dd'T'HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .toFormatter();

    private LenientLocalDateTimeParser() {
    }

    /**
     * 解析时间文本，空白字符串返回 {@code null}。
     *
     * @throws java.time.format.DateTimeParseException 两种格式均无法匹配时抛出
     */
    public static LocalDateTime parse(String text) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.isEmpty()) {
            return null;
        }
        DateTimeFormatter formatter = value.indexOf('T') > 0 ? ISO_FORMATTER : SPACE_FORMATTER;
        return LocalDateTime.parse(value, formatter);
    }
}
