package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 折线 / 柱状趋势通用数据点（安装趋势、使用趋势、安装分布-趋势模式共用）。
 */
@Data
public class TrendItemVO {

    /** 日期 yyyy-MM-dd（安装分布趋势模式为 MM-dd 标签） */
    private String date;

    /** 安装数量（安装趋势柱状图） */
    private Integer installCount;

    /** 安装数量增长率 %（安装趋势折线，正负均可） */
    private Double installGrowth;

    /** 调用次数（使用趋势主轴） */
    private Integer invokeCount;

    /** 使用用户数（使用趋势次轴） */
    private Integer userCount;
}
