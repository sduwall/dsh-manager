package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 当前周期 / 上一周期 加权安装成功率聚合（按安装次数加权）。
 */
@Data
public class CapabilityUseRatioAggVO {

    /** 当前周期加权成功率（无数据时为 null） */
    private Double cur;

    /** 上一周期加权成功率（无数据时为 null） */
    private Double prev;
}
