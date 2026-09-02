package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 单条插件/技能明细（含每日趋势），by-name 接口返回。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CapabilityDetailInfoVO extends CapabilityDetailRowVO {

    /** 每日调用/用户趋势（master-detail 右侧详情图） */
    private List<TrendItemVO> daily;

    /** 简述（可选） */
    private String description;

    /** 最近活跃时间（可选） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime recentActiveTime;
}
