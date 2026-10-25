package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 本地安装分布响应。
 */
@Data
public class DistributionResultVO {

    /** INSTALL_DIST / INSTALL_TREND（原样回显） */
    private String metric;

    private List<DistributionBucketVO> buckets;
}
