package com.dsh.manager.service.compat;

import java.util.EnumSet;
import java.util.Set;

/**
 * 版本修正工单的状态机（业界常见的 change-request 流程）。
 *
 * <pre>
 *   PENDING ──approve──> APPROVED ──apply ok──> APPLIED（终态）
 *      │                    │
 *      │                    └──apply fail──> APPLY_FAILED ──retry──> APPROVED …
 *      ├──reject──> REJECTED（终态）
 *      ├──withdraw（客户端撤单）──> WITHDRAWN（终态）
 *      └──timeout──> EXPIRED（终态）
 * </pre>
 *
 * <p>为什么「审批」和「生效」拆成两个状态：审批是人的决定，生效是系统的动作。
 * 拆开后，生效失败（比如目标配方已被别人改过、库里已无该 spec）不会把工单错落成
 * 「已批准」而让人误以为已经改好；管理员可以重试生效，失败原因也留在轨迹里。
 *
 * <p>只有 PENDING 可被审批：终态工单必须走「重新提交」（客户端再次上报，
 * 同一指纹复用同一行、报告次数 +1），不允许把已拒绝/已生效的工单直接翻状态。
 */
public enum CompatFixStatus {

    /** 已上报，等管理员审核。 */
    PENDING,
    /** 管理员已批准，系统正在/已尝试生效（瞬态中转）。 */
    APPROVED,
    /** 已生效，目标目录数据已按建议改写。 */
    APPLIED,
    /** 生效失败，留在管理员手里等待重试。 */
    APPLY_FAILED,
    /** 管理员驳回，不改任何数据。 */
    REJECTED,
    /** 客户端主动撤单（例如已升级运行时、或改用了别的配方）。 */
    WITHDRAWN,
    /** 超时未审，自动作废。 */
    EXPIRED;

    private static final Set<CompatFixStatus> TERMINAL =
            EnumSet.of(APPLIED, REJECTED, WITHDRAWN, EXPIRED);

    /** 是否终态（终态不再接受审批，只能重新提交）。 */
    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }

    /** 允许的下一状态；空集合表示终态。 */
    public Set<CompatFixStatus> allowedNext() {
        return switch (this) {
            case PENDING -> EnumSet.of(APPROVED, REJECTED, WITHDRAWN, EXPIRED);
            case APPROVED -> EnumSet.of(APPLIED, APPLY_FAILED);
            case APPLY_FAILED -> EnumSet.of(APPROVED, EXPIRED, WITHDRAWN);
            case APPLIED, REJECTED, WITHDRAWN, EXPIRED -> EnumSet.noneOf(CompatFixStatus.class);
        };
    }

    public boolean canTransitTo(CompatFixStatus next) {
        return next != null && allowedNext().contains(next);
    }

    /** 宽松解析：未知值按 PENDING 处理，避免脏数据让整条链路报错。 */
    public static CompatFixStatus of(String text) {
        if (text == null || text.isBlank()) {
            return PENDING;
        }
        try {
            return valueOf(text.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return PENDING;
        }
    }
}
