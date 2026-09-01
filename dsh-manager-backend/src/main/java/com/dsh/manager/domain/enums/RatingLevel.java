package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 意见反馈评分档位（5 档，五角星）。
 *
 * <p>文案为产品硬性约定：1 很糟糕 / 2 不满意 / 3 一般般 / 4 满意 / 5 超级赞；
 * 落库时同时保存文案快照（{@code rating_label}），避免文案调整影响历史数据。
 */
@Getter
@AllArgsConstructor
public enum RatingLevel {

    ONE(1, "很糟糕"),
    TWO(2, "不满意"),
    THREE(3, "一般般"),
    FOUR(4, "满意"),
    FIVE(5, "超级赞");

    private final int score;
    private final String label;

    /** 按分值取档位；越界返回 null。 */
    public static RatingLevel of(Integer score) {
        if (score == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(level -> level.score == score)
                .findFirst()
                .orElse(null);
    }

    /** 按分值取文案；越界返回 null。 */
    public static String labelOf(Integer score) {
        RatingLevel level = of(score);
        return level == null ? null : level.getLabel();
    }

    /** 低分阈值：≤ 该分值时需要引导用户选择问题类型。 */
    public static boolean needIssueTypes(Integer score) {
        return score != null && score <= 2;
    }
}
