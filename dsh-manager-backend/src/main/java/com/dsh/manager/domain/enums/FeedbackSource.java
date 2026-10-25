package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 意见反馈来源：WEB 管控台 / CLIENT 客户端（桌面端）。
 */
@Getter
@AllArgsConstructor
public enum FeedbackSource {

    WEB("管控台"),
    CLIENT("客户端");

    private final String label;

    /** 按 code 解析，未知返回 WEB（来源不影响主流程，兜底为管控台）。 */
    public static FeedbackSource fromCode(String code) {
        if (code == null || code.isEmpty()) {
            return WEB;
        }
        return Arrays.stream(values())
                .filter(s -> s.name().equalsIgnoreCase(code.trim()))
                .findFirst()
                .orElse(WEB);
    }
}
