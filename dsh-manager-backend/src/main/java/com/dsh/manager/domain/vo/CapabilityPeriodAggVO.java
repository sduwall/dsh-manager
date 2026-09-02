package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 当前周期 / 上一周期 安装·调用·用户 聚合（用于环比计算）。
 */
@Data
public class CapabilityPeriodAggVO {

    private long installCur;
    private long installPrev;
    private long invokeCur;
    private long invokePrev;
    private long userCur;
    private long userPrev;
}
