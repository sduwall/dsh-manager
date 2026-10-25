package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 安装趋势响应（柱 数量 + 折线 增长率 双 Y 轴）。
 */
@Data
public class InstallTrendResultVO {

    /** 折线强调指标：installGrowth / installCount（原样回显） */
    private String metric;

    private List<TrendItemVO> items;
}
