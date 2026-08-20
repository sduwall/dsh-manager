package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 在线统计概览 VO（在线总数 + 按租户/部门/版本聚合）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OnlineSummaryVO {

    private long onlineTotal;
    private List<KeyCount> byTenant;
    private List<KeyCount> byDepartment;
    private List<KeyCount> byVersion;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class KeyCount {
        private String key;
        private long count;
    }
}
