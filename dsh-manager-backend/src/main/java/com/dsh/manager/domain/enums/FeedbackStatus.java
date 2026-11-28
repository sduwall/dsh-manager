package com.dsh.manager.domain.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

/**
 * 意见反馈处理状态。
 *
 * <p>状态机（业界工单通用收敛口径）：
 * <pre>
 *   PENDING ──接单──> PROCESSING ──完成──> DONE
 *      └────────关单────────────────────>  │
 *      <────────退回──────────────────────┘
 *   DONE ──用户追评重开──> PROCESSING
 * </pre>
 * 允许 PENDING→DONE（无效/重复反馈直接关单）与 PROCESSING→PENDING（误接单退回），
 * 但所有流转必须经过 {@link #canTransitionTo(FeedbackStatus)} 校验，避免任意跳转
 * 造成统计口径失真。相同状态视为幂等（Service 层跳过写入）。
 */
@Getter
@AllArgsConstructor
public enum FeedbackStatus {

    PENDING("待处理"),
    PROCESSING("处理中"),
    DONE("已处理");

    private final String label;

    /** 每个状态允许流转到的目标集合。 */
    private static final EnumSet<FeedbackStatus> PENDING_TARGETS =
            EnumSet.of(FeedbackStatus.PROCESSING, FeedbackStatus.DONE);
    private static final EnumSet<FeedbackStatus> PROCESSING_TARGETS =
            EnumSet.of(FeedbackStatus.PENDING, FeedbackStatus.DONE);
    private static final EnumSet<FeedbackStatus> DONE_TARGETS =
            EnumSet.of(FeedbackStatus.PROCESSING);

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

    /** 目标状态是否合法（相同状态为幂等，统一返回 true）。 */
    public boolean canTransitionTo(FeedbackStatus target) {
        if (target == null || target == this) {
            return target == this;
        }
        return targets().contains(target);
    }

    /** 当前状态允许流转到的目标集合（只读视图）。 */
    public Set<FeedbackStatus> targets() {
        return switch (this) {
            case PENDING -> PENDING_TARGETS;
            case PROCESSING -> PROCESSING_TARGETS;
            case DONE -> DONE_TARGETS;
        };
    }

    /** 供错误信息展示的合法目标文案，如「待处理/已处理」。 */
    public String targetLabels() {
        StringBuilder sb = new StringBuilder();
        for (FeedbackStatus s : targets()) {
            if (sb.length() > 0) {
                sb.append('/');
            }
            sb.append(s.label);
        }
        return sb.toString();
    }
}
