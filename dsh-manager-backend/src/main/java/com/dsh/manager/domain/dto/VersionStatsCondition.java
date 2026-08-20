package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 版本分布统计查询条件（时间范围/租户/状态筛选，无分页）。
 */
@Data
public class VersionStatsCondition {

    /** 起始时间（按 login_time，含边界） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime startTime;

    /** 结束时间（按 login_time，含边界） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime endTime;

    /** 租户 ID */
    private String tenantId;

    /** 状态过滤：ONLINE/CLOSED/TIMEOUT，不传统计全部 */
    private String status;
}
