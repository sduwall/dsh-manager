package com.dsh.manager.domain.dto;

import lombok.Data;

/** 通知查询条件（管理端列表）。 */
@Data
public class NoticeQueryCondition {

    private String keyword;
    private String category;
    private int page = 1;
    private int size = 20;

    public int page() {
        return Math.max(1, page);
    }

    public int size() {
        return Math.max(1, Math.min(size, 100));
    }

    public String normalizedKeyword() {
        return keyword == null || keyword.isBlank() ? null : keyword.trim();
    }

    public String normalizedCategory() {
        return category == null || category.isBlank() || "ALL".equalsIgnoreCase(category)
                ? null : category.trim().toUpperCase();
    }
}
