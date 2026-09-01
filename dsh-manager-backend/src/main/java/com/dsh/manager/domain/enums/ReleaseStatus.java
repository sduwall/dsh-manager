package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 版本发布说明状态。
 *
 * <p>DRAFT 草稿（仅管理端可见）→ PUBLISHED 已发布（对外可见，写 publish_time）→
 * OFFLINE 已下线（对外不可见，保留 publish_time 便于重新发布时追溯）。
 */
@Getter
@AllArgsConstructor
public enum ReleaseStatus {

    DRAFT("草稿"),
    PUBLISHED("已发布"),
    OFFLINE("已下线");

    private final String label;

    /** 按 code 解析，未知返回 null（由调用方决定兜底策略）。 */
    public static ReleaseStatus fromCode(String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(s -> s.name().equalsIgnoreCase(code.trim()))
                .findFirst()
                .orElse(null);
    }

    /** 是否对外可见（已发布）。 */
    public boolean visible() {
        return this == PUBLISHED;
    }
}
