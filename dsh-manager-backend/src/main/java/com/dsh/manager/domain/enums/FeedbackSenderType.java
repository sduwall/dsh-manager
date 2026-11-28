package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 反馈对话流发送方类型。
 */
@Getter
@AllArgsConstructor
public enum FeedbackSenderType {

    USER("用户追评"),
    ADMIN("管理员回复"),
    SYSTEM("系统轨迹");

    private final String label;

    /** 按 code 解析，未知返回 null（调用方按需决定兜底）。 */
    public static FeedbackSenderType fromCode(String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(s -> s.name().equalsIgnoreCase(code.trim()))
                .findFirst()
                .orElse(null);
    }
}
