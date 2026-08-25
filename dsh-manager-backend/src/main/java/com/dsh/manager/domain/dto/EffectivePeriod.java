package com.dsh.manager.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 生效时间区间（每天的小时区间，左闭右开）。
 *
 * <p>如 {@code {startHour:1, endHour:4}} 表示每天 1:00~3:59 生效，4 点起不生效。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EffectivePeriod {

    /** 起始小时（0~23，含） */
    private Integer startHour;

    /** 结束小时（1~24，不含，须 &gt; startHour；24 表示生效至当天 23:59） */
    private Integer endHour;
}
