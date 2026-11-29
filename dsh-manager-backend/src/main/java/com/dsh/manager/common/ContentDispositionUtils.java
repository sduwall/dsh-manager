package com.dsh.manager.common;

import java.nio.charset.StandardCharsets;

/**
 * Content-Disposition 响应头构造工具。
 *
 * <p><b>为什么需要它</b>：HTTP/1.1 响应头的值只能是 ISO-8859-1 可表示的字符。
 * Tomcat 写头时按 ISO-8859-1 编码，遇到中文等非 Latin-1 字符会抛
 * {@link IllegalArgumentException} 并<b>把整个 Content-Disposition 头丢弃</b>，
 * 控制台刷一串 WARN 堆栈，且响应失去文件名（下载时另存为的名字会变）。
 * 反馈截图是用户上传的原始名（「屏幕截图 2026-04-11 215026.png」），
 * 必然触发；插件包、应用包同理。
 *
 * <p><b>怎么修</b>：按 RFC 6266 / RFC 5987 同时给出两份文件名：
 * <pre>
 * Content-Disposition: inline; filename="____.png"; filename*=UTF-8''%E5%B1%8F...
 * </pre>
 * <ul>
 *   <li>{@code filename}：纯 ASCII 回退值，给不认 RFC 5987 的老客户端
 *       （非 ASCII 字符替换为 {@code _}）；</li>
 *   <li>{@code filename*}：RFC 5987 的 UTF-8 百分号编码，保留原始中文名，
 *       现代浏览器优先使用它。</li>
 * </ul>
 * 两段都只含 ASCII 与百分号，Tomcat 能正常写出，不再丢头。
 */
public final class ContentDispositionUtils {

    /** RFC 5987 attr-char 白名单：{@code !#$&+-.^_`|~}（字母数字另算）。 */
    private static final String RFC5987_ATTR_CHARS = "!#$&+-.^_`|~";

    /** 十六进制大写表，用于百分号编码。 */
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    /** 无有效文件名时的占位名。 */
    private static final String FALLBACK_NAME = "download";

    private ContentDispositionUtils() {}

    /**
     * 内联预览（图片在浏览器里直接看，不触发另存为）。
     *
     * @param fileName 原始文件名，可含中文/空格
     * @return Content-Disposition 头的值（纯 ASCII，可安全写出）
     */
    public static String inline(String fileName) {
        return build("inline", fileName);
    }

    /**
     * 附件下载（浏览器另存为）。
     *
     * @param fileName 原始文件名，可含中文/空格
     * @return Content-Disposition 头的值（纯 ASCII，可安全写出）
     */
    public static String attachment(String fileName) {
        return build("attachment", fileName);
    }

    /**
     * 组装 Content-Disposition 头的值。
     *
     * @param disposition 处置方式（inline / attachment）
     * @param fileName    原始文件名
     * @return 形如 {@code inline; filename="x.png"; filename*=UTF-8''x.png}
     */
    private static String build(String disposition, String fileName) {
        String safe = sanitize(fileName);
        return disposition
                + "; filename=\"" + asciiFallback(safe) + "\""
                + "; filename*=UTF-8''" + rfc5987(safe);
    }

    /**
     * 清洗文件名：剔除会破坏响应头结构或引发响应头注入的字符。
     *
     * <p>CR/LF 必须去掉（否则可注入额外响应头）；引号会破坏
     * {@code filename="..."} 的引号配对；反斜杠在部分客户端被当转义符。
     * 其余控制字符（0x00-0x1F、0x7F）一并剔除。
     */
    private static String sanitize(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return FALLBACK_NAME;
        }
        StringBuilder sb = new StringBuilder(fileName.length());
        for (int i = 0; i < fileName.length(); i++) {
            char c = fileName.charAt(i);
            if (c == '\r' || c == '\n') {
                sb.append(' ');
            } else if (c == '"') {
                sb.append('\'');
            } else if (c == '\\') {
                sb.append('_');
            } else if (c < 0x20 || c == 0x7F) {
                // 其余控制字符直接丢弃
                continue;
            } else {
                sb.append(c);
            }
        }
        String cleaned = sb.toString().trim();
        return cleaned.isEmpty() ? FALLBACK_NAME : cleaned;
    }

    /**
     * 生成 ASCII 回退文件名：非 ASCII 字符替换为 {@code _}。
     *
     * <p>老客户端只读 {@code filename}，回退值必须是纯 ASCII，
     * 否则 Tomcat 写头时又会踩同一个坑。
     */
    private static String asciiFallback(String fileName) {
        StringBuilder sb = new StringBuilder(fileName.length());
        for (int i = 0; i < fileName.length(); i++) {
            char c = fileName.charAt(i);
            sb.append(c < 0x80 ? c : '_');
        }
        String ascii = sb.toString().trim();
        if (ascii.isEmpty()) {
            return FALLBACK_NAME;
        }
        // 主干（去掉扩展名）整段都是替换出来的下划线时，回退名没有可读性，
        // 换成占位名 + 原扩展名，如「截图.png」→「download.png」
        int dot = ascii.lastIndexOf('.');
        String stem = dot > 0 ? ascii.substring(0, dot) : ascii;
        String ext = dot > 0 ? ascii.substring(dot) : "";
        if (stem.chars().allMatch(c -> c == '_')) {
            return FALLBACK_NAME + ext;
        }
        return ascii;
    }

    /**
     * RFC 5987 的 UTF-8 百分号编码（{@code filename*} 的取值）。
     *
     * <p>attr-char 之外的所有字节一律编码为 {@code %XX}，
     * 结果只含 ASCII，Tomcat 可直接写出。
     */
    private static String rfc5987(String fileName) {
        byte[] bytes = fileName.getBytes(StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder(bytes.length * 3);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if (isAttrChar(c)) {
                sb.append((char) c);
            } else {
                sb.append('%');
                sb.append(HEX[c >> 4]);
                sb.append(HEX[c & 0x0F]);
            }
        }
        return sb.toString();
    }

    /** 是否属于 RFC 5987 的 attr-char（字母、数字或白名单符号）。 */
    private static boolean isAttrChar(int c) {
        return (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || RFC5987_ATTR_CHARS.indexOf(c) >= 0;
    }
}
