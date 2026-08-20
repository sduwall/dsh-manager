package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 版本分布统计 VO（在线数/总数/占比）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VersionStatVO {

    private String clientVersion;
    private long onlineCount;
    private long totalCount;
    /** 占比 0~1（保留 3 位小数） */
    private double ratio;
}
