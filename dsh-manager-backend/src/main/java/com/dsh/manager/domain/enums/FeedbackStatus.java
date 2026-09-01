package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 意见反馈处理状态。
 */
@Getter
@AllArgsConstructor
public enum FeedbackStatus {

    PENDING("待处理"),
    PROCESSING("处理中"),
    DONE("已处理");

    private final String label;

    /** 按 code 解析，未知返回 null。 */
    public static FeedbackStatus fromCode(String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(s -> s.name().equalsIgnoreCase(code.trim()))
                .findFirst()
                .orElse(null);
    }
}
