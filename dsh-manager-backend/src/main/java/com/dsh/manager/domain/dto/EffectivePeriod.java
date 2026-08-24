package com.dsh.manager.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 生效时间区间（每天的小时闭区间，取值 0~23）。
 *
 * <p>如 {@code {startHour:1, endHour:4}} 表示每天 01:00~04:59 生效。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EffectivePeriod {

    /** 起始小时（0~23，含） */
    private Integer startHour;

    /** 结束小时（0~23，含，须 ≥ startHour） */
    private Integer endHour;
}
