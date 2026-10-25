package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 本地安装分布区间桶。
 *
 * <p>两种模式下 {@code userCount} 语义统一为「<b>安装</b>去重用户数」，与前端 Y 轴「安装用户数」一致：
 * <ul>
 *   <li>INSTALL_DIST：label 为安装数量区间（如「0-5 个」），userCount = 落在该区间的去重用户数，
 *       installCount = 该区间用户的有效安装条目数合计。</li>
 *   <li>INSTALL_TREND：label 为 MM-dd，userCount = 当日安装成功去重用户数
 *       （取自 CapabilityDailyAggVO#installUserCount，<b>不是</b>调用用户数），installCount = 当日安装操作数。</li>
 * </ul>
 */
@Data
public class DistributionBucketVO {

    /** 区间/日期标签 */
    private String label;

    /** 安装去重用户数（前端展示为「安装用户数」） */
    private int userCount;

    /** 安装数 */
    private int installCount;
}
