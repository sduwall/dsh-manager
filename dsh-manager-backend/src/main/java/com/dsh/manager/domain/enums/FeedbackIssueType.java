package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 反馈问题类型（低分场景归类，选填，便于产品侧分类统计）。
 */
@Getter
@AllArgsConstructor
public enum FeedbackIssueType {

    CRASH("崩溃闪退"),
    PERF_SLOW("卡顿性能"),
    FUNCTION_ERROR("功能异常"),
    DATA_ERROR("数据错误"),
    UI_UX("界面体验"),
    OTHER("其他");

    private final String label;

    /** 按 code 解析，未知返回 null（非法值由调用方按 40001 处理）。 */
    public static FeedbackIssueType fromCode(String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        return Arrays.stream(values())
                .filter(t -> t.name().equals(code.trim().toUpperCase()))
                .findFirst()
                .orElse(null);
    }

    /**
     * 解析并校验类型集合，返回去重后的 code 集合。
     *
     * @param types 类型 code 列表
     * @return 去重后的合法 code 集合（保持传入顺序）
     * @throws IllegalArgumentException 存在非法 code 时抛出
     */
    public static Set<String> parseAndValidate(java.util.List<String> types) {
        Set<String> result = new LinkedHashSet<>();
        if (types == null) {
            return result;
        }
        for (String type : types) {
            if (type == null || type.trim().isEmpty()) {
                continue;
            }
            FeedbackIssueType parsed = fromCode(type);
            if (parsed == null) {
                throw new IllegalArgumentException("未知的问题类型: " + type);
            }
            result.add(parsed.name());
        }
        return result;
    }

    /** 按逗号分隔字符串还原为标签文案（用于列表展示）。 */
    public static String toLabels(String csv) {
        if (csv == null || csv.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (String code : csv.split(",")) {
            FeedbackIssueType type = fromCode(code);
            if (type == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('、');
            }
            sb.append(type.getLabel());
        }
        return sb.length() == 0 ? null : sb.toString();
    }
}
