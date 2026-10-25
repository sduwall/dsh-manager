package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 版本更新内容分节 key（新增功能 / 修复 / 其他变动）。
 *
 * <p>后端以 Markdown 分节标题解析，标题支持中英文别名；未识别的分节统一归入
 * {@link #OTHER}，保证内容不丢失。
 */
@Getter
@AllArgsConstructor
public enum ReleaseSectionKey {

    FEATURE("新增功能", new String[]{"新增功能", "新功能", "特性", "功能", "features", "feature", "new"}),
    FIX("修复", new String[]{"修复", "问题修复", "bug修复", "bug 修复", "缺陷修复", "fixes", "fix", "bugfixes"}),
    OTHER("其他变动", new String[]{"其他变动", "其他", "其他变更", "变更", "调整", "others", "other", "changes"});

    private final String label;
    private final String[] aliases;

    /**
     * 按分节标题解析 key。
     *
     * @param title Markdown 中的分节标题（如 {@code "## 新增功能"} 去掉 # 后的文本）
     * @return 命中的分节 key；未命中返回 {@link #OTHER}
     */
    public static ReleaseSectionKey of(String title) {
        if (title == null) {
            return OTHER;
        }
        String normalized = title.trim()
                .replaceAll("^#+\\s*", "")
                .replaceAll("[*\\s]", "")
                .toLowerCase();
        return Arrays.stream(values())
                .filter(key -> Arrays.stream(key.aliases)
                        .anyMatch(alias -> alias.replaceAll("[*\\s]", "").toLowerCase().equals(normalized)))
                .findFirst()
                .orElse(OTHER);
    }

    /** 展示名（用于下发结构化分节的 label）。 */
    public String label() {
        return label;
    }
}
