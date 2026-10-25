package com.dsh.manager.common;

import com.dsh.manager.domain.enums.ReleaseSectionKey;
import com.dsh.manager.domain.vo.ReleaseSectionVO;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 版本更新内容 Markdown 渲染工具（受控子集）。
 *
 * <p>支持语法：分节标题（{@code ## 新增功能}）、无序列表（{@code - / * / +}）、
 * 有序列表（{@code 1.}）、加粗（{@code **text**}）、行内代码（{@code `code`}）、
 * 链接（{@code [text](url)}）。其余语法按纯文本处理，保证"不丢内容"。
 *
 * <p><b>安全策略</b>：先转义再按白名单"构造"标签（而非先渲染再过滤），
 * 因此 {@code <script>}、{@code on*} 事件、{@code javascript:} 协议不可能进入输出，
 * 生成的 HTML 可安全用于前端 {@code v-html} 与客户端 WebView。
 *
 * <p>无状态，集群多实例结果一致。
 */
public final class MarkdownRenderUtil {

    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s*(.*)$");
    private static final Pattern UL_ITEM = Pattern.compile("^[-*+]\\s+(.*)$");
    private static final Pattern OL_ITEM = Pattern.compile("^\\d+[.)]\\s+(.*)$");
    private static final Pattern BLANK_HEADING = Pattern.compile("^#+\\s*$");

    private MarkdownRenderUtil() {}

    /**
     * 将 Markdown 原文解析为结构化分节（新增功能 / 修复 / 其他变动）。
     *
     * <p>未识别的分节标题归入「其他变动」；无分节标题的纯列表内容整体归入「其他变动」。
     * 输出顺序固定为 FEATURE → FIX → OTHER，空分节不返回。
     *
     * @param md Markdown 原文
     * @return 分节列表（无内容时返回空列表）
     */
    public static List<ReleaseSectionVO> parseSections(String md) {
        Map<ReleaseSectionKey, ReleaseSectionVO> bucket = new LinkedHashMap<>();
        if (md == null || md.trim().isEmpty()) {
            return new ArrayList<>();
        }

        ReleaseSectionKey current = ReleaseSectionKey.OTHER;
        for (String rawLine : md.split("\\R")) {
            String line = rawLine == null ? "" : rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher heading = HEADING.matcher(line);
            if (heading.matches() && !BLANK_HEADING.matcher(line).matches()) {
                current = ReleaseSectionKey.of(heading.group(2));
                continue;
            }
            String item = line;
            Matcher ul = UL_ITEM.matcher(line);
            if (ul.matches()) {
                item = ul.group(1).trim();
            } else {
                Matcher ol = OL_ITEM.matcher(line);
                if (ol.matches()) {
                    item = ol.group(1).trim();
                }
            }
            if (item.isEmpty()) {
                continue;
            }
            bucket.computeIfAbsent(current, k -> new ReleaseSectionVO(k.name(), k.label())).getItems().add(item);
        }

        List<ReleaseSectionVO> result = new ArrayList<>();
        for (ReleaseSectionKey key : ReleaseSectionKey.values()) {
            ReleaseSectionVO section = bucket.get(key);
            if (section != null && !section.getItems().isEmpty()) {
                result.add(section);
            }
        }
        return result;
    }

    /**
     * 将 Markdown 原文渲染为安全的 HTML（白名单构造，可直接用于展示）。
     *
     * @param md Markdown 原文
     * @return 安全 HTML；无内容时返回空串
     */
    public static String toSafeHtml(String md) {
        List<ReleaseSectionVO> sections = parseSections(md);
        if (sections.isEmpty()) {
            return "";
        }
        StringBuilder html = new StringBuilder();
        for (ReleaseSectionVO section : sections) {
            html.append("<h3 class=\"release-section-title\">").append(escapeHtml(section.getLabel())).append("</h3>");
            html.append("<ul class=\"release-section-list\">");
            for (String item : section.getItems()) {
                html.append("<li>").append(inlineToHtml(item)).append("</li>");
            }
            html.append("</ul>");
        }
        return html.toString();
    }

    /** 行内语法渲染：加粗 / 行内代码 / 链接，其余字符转义输出。 */
    public static String inlineToHtml(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        int i = 0;
        int n = raw.length();
        while (i < n) {
            char c = raw.charAt(i);
            // 行内代码：`code`
            if (c == '`') {
                int end = raw.indexOf('`', i + 1);
                if (end > i + 1) {
                    out.append("<code>").append(escapeHtml(raw.substring(i + 1, end))).append("</code>");
                    i = end + 1;
                    continue;
                }
            }
            // 加粗：**text**
            if (c == '*' && i + 1 < n && raw.charAt(i + 1) == '*') {
                int end = raw.indexOf("**", i + 2);
                if (end > i + 1) {
                    out.append("<strong>").append(inlineToHtml(raw.substring(i + 2, end))).append("</strong>");
                    i = end + 2;
                    continue;
                }
            }
            // 链接：[text](url)
            if (c == '[') {
                int close = raw.indexOf(']', i + 1);
                if (close > i + 1 && close + 1 < n && raw.charAt(close + 1) == '(') {
                    int end = findClosingParen(raw, close + 1);
                    if (end > close + 2) {
                        String text = raw.substring(i + 1, close);
                        String url = raw.substring(close + 2, end).trim();
                        out.append(linkOrText(text, url));
                        i = end + 1;
                        continue;
                    }
                }
            }
            out.append(escapeHtml(String.valueOf(c)));
            i++;
        }
        return out.toString();
    }

    /**
     * 从 openIdx（'(' 所在下标）开始查找配对的 ')'，支持嵌套括号。
     *
     * <p>链接 URL 中可能含括号（如 {@code javascript:alert(1)}），简单取第一个 ')'
     * 会提前截断，导致协议判定与实际 URL 不一致并残留尾巴字符。
     *
     * @return 配对 ')' 的下标；未配对返回 -1
     */
    private static int findClosingParen(String raw, int openIdx) {
        int depth = 0;
        for (int i = openIdx; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    /** 链接（协议白名单）或退化为纯文本。 */
    private static String linkOrText(String text, String url) {
        if (!isSafeUrl(url)) {
            return inlineToHtml(text);
        }
        return "<a href=\"" + escapeHtml(url) + "\" target=\"_blank\" rel=\"noopener noreferrer\">"
                + inlineToHtml(text) + "</a>";
    }

    /** URL 协议白名单：http/https/mailto 与相对路径。 */
    static boolean isSafeUrl(String url) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) {
            return false;
        }
        if (u.startsWith("/") || u.startsWith("#")) {
            return true;
        }
        int colon = u.indexOf(':');
        if (colon < 0) {
            return true;
        }
        String scheme = u.substring(0, colon).toLowerCase();
        return "http".equals(scheme) || "https".equals(scheme) || "mailto".equals(scheme);
    }

    /** HTML 转义（& < > " '）。 */
    public static String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            switch (s.charAt(i)) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(s.charAt(i));
            }
        }
        return out.toString();
    }
}
