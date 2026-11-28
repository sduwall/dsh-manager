package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 严重程度（用户提交时选择，选填单选），便于管控端排优先级。
 */
@Getter
@AllArgsConstructor
public enum FeedbackSeverity {

    MINOR("轻微"),
    NORMAL("一般"),
    MAJOR("严重"),
    BLOCKER("阻塞");

    private final String label;

    /** 按 code 解析，未知或空返回 null（选填字段）。 */
    public static FeedbackSeverity fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(s -> s.name().equalsIgnoreCase(code.trim()))
                .findFirst()
                .orElse(null);
    }

    /** 展示文案；未知 code 原样返回。 */
    public static String labelOf(String code) {
        FeedbackSeverity s = fromCode(code);
        return s == null ? code : s.getLabel();
    }
}
