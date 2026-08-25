package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 生效时间区间展示对象（左闭右开，小时补上分钟）。
 *
 * <p>如 {@code {startHour:"1:00", endHour:"4:00"}} 表示每天 1:00~3:59 生效，4 点起不生效。
 * 字段名与入参保持一致，仅取值由整数改为带分钟的字符串。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EffectivePeriodVO {

    /** 起始时间（含），格式 {@code H:00} */
    private String startHour;

    /** 结束时间（不含），格式 {@code H:00}，可为 {@code 24:00} */
    private String endHour;
}
