package com.dsh.manager.common;

import org.apache.tomcat.util.buf.MessageBytes;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Content-Disposition 头构造测试。
 *
 * <p>核心约束：<b>整个头的值必须能被 ISO-8859-1 编码</b>（即纯 ASCII），
 * 否则 Tomcat 写头时抛 IllegalArgumentException 并丢弃该头。
 */
class ContentDispositionUtilsTest {

    @Test
    void 中文文件名_头值保持纯ASCII且带RFC5987原始名() {
        String header = ContentDispositionUtils.inline("屏幕截图 2026-04-11 215026.png");

        // Tomcat 写头的前提：整串可被 ISO-8859-1 编码
        assertThat(header).matches("^[\\x00-\\x7F]*$");
        assertThat(header).contains("filename=\"");
        assertThat(header).contains("filename*=UTF-8''");

        // RFC 5987 段应还原回原始中文名
        String encoded = header.substring(header.indexOf("filename*=UTF-8''") + "filename*=UTF-8''".length());
        assertThat(decodeRfc5987(encoded)).isEqualTo("屏幕截图 2026-04-11 215026.png");
    }

    @Test
    void 纯ASCII文件名_原样保留在filename中() {
        String header = ContentDispositionUtils.attachment("plugin-1.0.0.zip");

        assertThat(header).isEqualTo("attachment; filename=\"plugin-1.0.0.zip\"; filename*=UTF-8''plugin-1.0.0.zip");
    }

    @Test
    void 换行与引号被清洗_防响应头注入() {
        String header = ContentDispositionUtils.inline("a\"b\r\nX-Injected: 1.png");

        // 不允许出现 CR/LF，否则可注入额外响应头
        assertThat(header).doesNotContain("\r").doesNotContain("\n");
        // 引号被替换，头结构不被破坏（CR 与 LF 各自替换为一个空格）
        assertThat(header).contains("filename=\"a'b  X-Injected: 1.png\"");
    }

    @Test
    void 反斜杠被替换_避免客户端转义歧义() {
        String header = ContentDispositionUtils.attachment("a\\b.png");

        assertThat(header).contains("filename=\"a_b.png\"");
    }

    @Test
    void 空值与纯中文名_回退为可读占位名() {
        assertThat(ContentDispositionUtils.inline(null)).contains("filename=\"download\"");
        assertThat(ContentDispositionUtils.inline("   ")).contains("filename=\"download\"");
        // 纯中文名（无 ASCII 主体）→ 占位名 + 扩展名
        assertThat(ContentDispositionUtils.inline("截图.png")).contains("filename=\"download.png\"");
    }

    @Test
    void inline与attachment_处置方式正确() {
        assertThat(ContentDispositionUtils.inline("a.png")).startsWith("inline; ");
        assertThat(ContentDispositionUtils.attachment("a.png")).startsWith("attachment; ");
    }

    /**
     * 用 Tomcat 自己的编码逻辑验证：这是原始故障的判定点。
     *
     * <p>Tomcat 写响应头时按 ISO-8859-1 编码 header 值（{@code MessageBytes.toBytes}），
     * 遇到非 Latin-1 字符抛 {@link IllegalArgumentException} 并丢弃整个头。
     * 原写法（中文直接拼进 filename）会命中，修复后不再命中。
     */
    @Test
    void Tomcat写头时不再抛编码异常_原写法会抛() {
        String fileName = "屏幕截图 2026-04-11 215026.png";

        // 原写法：必然抛异常（与线上日志同一处代码路径）
        assertThatThrownBy(() -> tomcatEncode("inline; filename=\"" + fileName + "\""))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be encoded");

        // 修复后：Tomcat 可正常写出该头
        assertThatCode(() -> tomcatEncode(ContentDispositionUtils.inline(fileName)))
                .doesNotThrowAnyException();
    }

    /** 模拟 Tomcat 写响应头时的编码动作（非 Latin-1 字符会抛 IllegalArgumentException）。 */
    private void tomcatEncode(String header) {
        MessageBytes bytes = MessageBytes.newInstance();
        bytes.setString(header);
        bytes.toBytes();
    }

    /** 还原 RFC 5987 百分号编码，用于断言原始文件名确实被保留。 */
    private String decodeRfc5987(String encoded) {
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < encoded.length(); i++) {
            char c = encoded.charAt(i);
            if (c == '%') {
                buf.write(Integer.parseInt(encoded.substring(i + 1, i + 3), 16));
                i += 2;
            } else {
                buf.write(c);
            }
        }
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }
}
