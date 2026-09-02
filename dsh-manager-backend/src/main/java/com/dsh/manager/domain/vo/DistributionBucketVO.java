package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 本地安装分布区间桶。
 *
 * <p>INSTALL_DIST 模式：label 为安装数量区间（如「0-5 个」），installCount 为近似安装总数；
 * INSTALL_TREND 模式：label 为 MM-dd，installCount 为当日安装数。
 */
@Data
public class DistributionBucketVO {

    /** 区间/日期标签 */
    private String label;

    /** 用户数 */
    private int userCount;

    /** 安装数 */
    private int installCount;
}
