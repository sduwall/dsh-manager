package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 反馈类型（用户提交时选择，常显单选）。
 *
 * <p>与「问题类型」互补：本枚举表达用户意图（报问题 / 提建议 / 体验优化），
 * {@link FeedbackIssueType} 表达具体问题归类（低分场景展开）。两者独立存储。
 */
@Getter
@AllArgsConstructor
public enum FeedbackType {

    ISSUE("问题反馈"),
    SUGGESTION("功能建议"),
    EXPERIENCE("体验优化"),
    OTHER("其他");

    private final String label;

    /** 按 code 解析，未知或空返回 null（选填字段，null 表示未选）。 */
    public static FeedbackType fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(t -> t.name().equalsIgnoreCase(code.trim()))
                .findFirst()
                .orElse(null);
    }

    /** 展示文案；未知 code 原样返回，避免吞数据。 */
    public static String labelOf(String code) {
        FeedbackType t = fromCode(code);
        return t == null ? code : t.getLabel();
    }
}
