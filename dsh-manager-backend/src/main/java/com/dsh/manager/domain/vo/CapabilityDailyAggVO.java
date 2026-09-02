package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDate;

/**
 * 每日聚合中间结果（按日汇总安装/调用/用户），供趋势与分布计算复用。
 */
@Data
public class CapabilityDailyAggVO {

    /** 统计日期 */
    private LocalDate statDate;

    private long installCount;
    private long invokeCount;
    private int userCount;
}
