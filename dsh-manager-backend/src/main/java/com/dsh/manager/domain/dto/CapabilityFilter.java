package com.dsh.manager.domain.dto;

import lombok.Data;

/**
 * 能力生态分析公共筛选条件（总览/趋势/分布/明细/单条明细共用）。
 *
 * <p>与需求 §3 公共筛选参数一致；{@code rangeDays} 与 {@code startTime/endTime} 二选一，
 * 服务端解析为日期区间（见 {@code CapabilityService#resolveRange}）。
 */
@Data
public class CapabilityFilter {

    /** PLUGIN 插件 / SKILL 技能（缺省 PLUGIN） */
    private String type;

    /** 快捷档：7 / 30 / 90 天（与 startTime/endTime 互斥，缺省 7） */
    private Integer rangeDays;

    /** 开始时间 yyyy-MM-dd（可选） */
    private String startTime;

    /** 结束时间 yyyy-MM-dd（可选） */
    private String endTime;

    /** 租户 ID；空表示全部（含全局共享项） */
    private String tenantId;

    /** 名称模糊匹配（可选） */
    private String name;

    /** 能力编码精确匹配（可选）；与 name 同时给定时用于区分同名能力项 */
    private String capCode;
}
