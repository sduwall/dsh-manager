package com.dsh.manager.common;

import com.dsh.manager.domain.vo.ReleaseSectionVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 版本更新内容 Markdown 渲染测试：三段式分节解析、别名兼容、安全 HTML（XSS 防护）。
 */
class MarkdownRenderUtilTest {

    private static final String MD = String.join("\n",
            "## 新增功能",
            "- 支持意见反馈提交",
            "- 支持 **版本情况** 展示",
            "",
            "## 修复",
            "- 修复分页条件丢失问题",
            "",
            "## 其他变动",
            "- 轮询间隔调整为 30 秒");

    @Test
    void parseSections_三段式_按顺序输出() {
        List<ReleaseSectionVO> sections = MarkdownRenderUtil.parseSections(MD);

        assertThat(sections).hasSize(3);
        assertThat(sections.get(0).getKey()).isEqualTo("FEATURE");
        assertThat(sections.get(0).getLabel()).isEqualTo("新增功能");
        assertThat(sections.get(0).getItems()).containsExactly("支持意见反馈提交", "支持 **版本情况** 展示");
        assertThat(sections.get(1).getKey()).isEqualTo("FIX");
        assertThat(sections.get(1).getItems()).containsExactly("修复分页条件丢失问题");
        assertThat(sections.get(2).getKey()).isEqualTo("OTHER");
        assertThat(sections.get(2).getItems()).containsExactly("轮询间隔调整为 30 秒");
    }

    @Test
    void parseSections_英文别名与未识别分节_归入其他变动() {
        List<ReleaseSectionVO> sections = MarkdownRenderUtil.parseSections(String.join("\n",
                "## Features",
                "- a",
                "## Bugfixes",
                "- b",
                "## 随便一个标题",
                "- c"));

        assertThat(sections).hasSize(3);
        assertThat(sections.get(0).getKey()).isEqualTo("FEATURE");
        assertThat(sections.get(1).getKey()).isEqualTo("FIX");
        assertThat(sections.get(2).getKey()).isEqualTo("OTHER");
        assertThat(sections.get(2).getItems()).containsExactly("c");
    }

    @Test
    void parseSections_无分节标题_整体归入其他变动() {
        List<ReleaseSectionVO> sections = MarkdownRenderUtil.parseSections("- a\n* b\n1. c");

        assertThat(sections).hasSize(1);
        assertThat(sections.get(0).getKey()).isEqualTo("OTHER");
        assertThat(sections.get(0).getItems()).containsExactly("a", "b", "c");
    }

    @Test
    void parseSections_空内容_返回空列表() {
        assertThat(MarkdownRenderUtil.parseSections(null)).isEmpty();
        assertThat(MarkdownRenderUtil.parseSections("   ")).isEmpty();
    }

    @Test
    void toSafeHtml_渲染标题与列表() {
        String html = MarkdownRenderUtil.toSafeHtml(MD);

        assertThat(html).contains("<h3 class=\"release-section-title\">新增功能</h3>");
        assertThat(html).contains("<li>支持 <strong>版本情况</strong> 展示</li>");
        assertThat(html).contains("<li>修复分页条件丢失问题</li>");
    }

    @Test
    void toSafeHtml_脚本与危险协议_被转义不进入输出() {
        String md = "- <script>alert(1)</script>\n- [点我](javascript:alert(1))\n- [正常](https://example.com)";
        String html = MarkdownRenderUtil.toSafeHtml(md);

        assertThat(html).doesNotContain("<script>");
        assertThat(html).doesNotContain("javascript:");
        assertThat(html).contains("&lt;script&gt;");
        assertThat(html).contains("https://example.com");
        assertThat(html).contains("rel=\"noopener noreferrer\"");
    }

    @Test
    void toSafeHtml_行内代码与空内容() {
        assertThat(MarkdownRenderUtil.toSafeHtml("- 使用 `dsh.release` 配置"))
                .contains("<code>dsh.release</code>");
        assertThat(MarkdownRenderUtil.toSafeHtml(null)).isEmpty();
    }

    @Test
    void inlineToHtml_链接含嵌套括号_按配对括号截断且危险协议退化为文本() {
        // URL 内含括号：需按配对括号截断，否则会提前截断并残留尾巴字符
        assertThat(MarkdownRenderUtil.inlineToHtml("[点我](javascript:alert(1))"))
                .isEqualTo("点我")
                .doesNotContain("href")
                .doesNotContain(")");
        // 正常链接仍可用，且与前端渲染保持一致
        assertThat(MarkdownRenderUtil.inlineToHtml("[文档](https://a.com/x)"))
                .contains("href=\"https://a.com/x\"")
                .contains("rel=\"noopener noreferrer\"");
    }

    @Test
    void inlineToHtml_属性引号被转义() {
        String html = MarkdownRenderUtil.inlineToHtml("\"onload\"=&\"x\"");
        assertThat(html).contains("&quot;");
    }

    @Test
    void isSafeUrl_协议白名单() {
        assertThat(MarkdownRenderUtil.isSafeUrl("https://a.com")).isTrue();
        assertThat(MarkdownRenderUtil.isSafeUrl("http://a.com")).isTrue();
        assertThat(MarkdownRenderUtil.isSafeUrl("mailto:a@b.com")).isTrue();
        assertThat(MarkdownRenderUtil.isSafeUrl("/settings")).isTrue();
        assertThat(MarkdownRenderUtil.isSafeUrl("javascript:alert(1)")).isFalse();
        assertThat(MarkdownRenderUtil.isSafeUrl("data:text/html;base64,x")).isFalse();
    }
}
