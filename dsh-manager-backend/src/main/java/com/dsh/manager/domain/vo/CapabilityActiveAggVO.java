package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 当前周期 / 上一周期 活跃能力项数聚合（用于总数周环比）。
 */
@Data
public class CapabilityActiveAggVO {

    private long activeCur;
    private long activePrev;
}
