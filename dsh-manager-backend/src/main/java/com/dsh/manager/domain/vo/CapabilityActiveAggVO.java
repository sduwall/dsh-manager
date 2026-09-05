package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 当前周期 / 上一周期 「有效」能力项数聚合（用于能力数量卡与其环比）。
 *
 * <p>有效 = 存在用户「安装成功且之后未卸载」；按 (能力项, 用户) 判定，能力项去重计数。
 */
@Data
public class CapabilityActiveAggVO {

    private long activeCur;
    private long activePrev;
}
