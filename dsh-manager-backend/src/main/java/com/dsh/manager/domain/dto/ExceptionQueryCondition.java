package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 异常会话列表查询条件（分页 + 时间范围/租户/版本筛选）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ExceptionQueryCondition extends PageQuery {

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

    /** 客户端版本 */
    private String clientVersion;
}
