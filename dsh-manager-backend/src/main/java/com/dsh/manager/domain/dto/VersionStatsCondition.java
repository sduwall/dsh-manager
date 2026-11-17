package com.dsh.manager.domain.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 版本分布统计查询条件（时间范围/租户筛选，无分页）。
 *
 * <p>统计窗口按 {@code login_time} 过滤；“每台设备取窗口内最后一次登录版本”的收敛
 * 与会话流量统计共用同一筛选条件，保证装机口径与流量口径落在同一批数据上。
 */
@Data
public class VersionStatsCondition {

    /** 起始时间（按 login_time，含边界）。支持 {@code yyyy-MM-dd HH:mm:ss} 与 ISO {@code yyyy-MM-ddTHH:mm:ss} */
    private LocalDateTime startTime;

    /** 结束时间（按 login_time，含边界）。 */
    private LocalDateTime endTime;

    /** 租户 ID */
    private String tenantId;

    /**
     * 已废弃：会话状态是会话属性，不是版本维度。
     *
     * <p>保留字段仅为兼容旧调用方传参，服务端不再使用它过滤——按状态筛选会让
     * “在线数”恒为 0 或让装机口径与流量口径错配。前端已移除该筛选项。
     */
    @Deprecated
    private String status;
}
