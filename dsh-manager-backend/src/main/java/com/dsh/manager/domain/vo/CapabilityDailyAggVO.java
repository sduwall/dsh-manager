package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDate;

/**
 * 每日聚合中间结果（按日汇总安装/调用/用户），供趋势与分布计算复用。
 *
 * <p><b>两个「用户数」口径不同，切勿混用</b>：
 * <ul>
 *   <li>{@code userCount}：当日<b>调用</b>去重用户数（来自 invoke_log），用于「使用趋势」。</li>
 *   <li>{@code installUserCount}：当日<b>安装成功</b>去重用户数（来自 install_log，ins_op=1 且 install_status=1），
 *       用于「本地安装分布 - 安装趋势」。</li>
 * </ul>
 * 早期版本安装趋势错用了 {@code userCount}（调用用户数），导致「安装分布」图里画的其实是调用用户。
 */
@Data
public class CapabilityDailyAggVO {

    /** 统计日期 */
    private LocalDate statDate;

    private long installCount;
    private long invokeCount;

    /** 当日调用去重用户数（invoke_log） */
    private int userCount;

    /** 当日安装成功去重用户数（install_log，ins_op=1 AND install_status=1） */
    private int installUserCount;
}
