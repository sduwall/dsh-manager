package com.dsh.manager.domain.dto;

import lombok.Data;

/** 版本修正工单的审核动作：批准 / 驳回（批准时可附修订后的建议）。 */
@Data
public class CompatFixReviewRequest {

    /** APPROVE / REJECT。 */
    private String action;

    private String comment;

    /**
     * 可选：管理员修订后的建议。为空则沿用服务端生成的原建议。
     * 批准前会再校验一次，防止审核期间目标数据已被改动。
     */
    private CompatFixProposal proposal;
}
