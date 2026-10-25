package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 当前周期 / 上一周期 「窗口内安装过」的能力项数聚合（用于能力数量卡与其环比）。
 *
 * <p><b>口径（2026-09-07 调整）</b>：窗口内存在用户「安装成功」即计 1 个，<b>不排除之后卸载的</b>。
 * 卸载是发生在安装之后的历史行为，不影响「该能力项在本窗口被安装使用过」这一事实；
 * 早期版本要求「最后一次安装成功时间晚于最后一次卸载时间」，会把「装了又卸」的用户整组剔除，
 * 导致能力数量与本地安装分布随卸载事件增加而持续缩水。
 */
@Data
public class CapabilityInstalledAggVO {

    private long installedCur;
    private long installedPrev;
}
