package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.dsh.manager.domain.enums.ReportType;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端状态上报请求 DTO（覆盖需求 5.4 全部字段）。
 *
 * <p>公共必填字段（reportType/clientId/loginTime）由分发层校验；
 * 类型特定必填（LOGIN.userIp 等）在对应处理器校验，校验失败返回 40001。
 */
@Data
public class ReportRequest {

    /** 上报类型：LOGIN/HEARTBEAT/CLOSE（必填） */
    private ReportType reportType;

    /** 客户端唯一标识（必填） */
    private String clientId;

    /** 用户 ID（LOGIN 携带） */
    private String userId;

    /** 用户名（LOGIN 携带） */
    private String userName;

    /** 部门（LOGIN 携带） */
    private String department;

    /** 租户 ID（LOGIN 携带） */
    private String tenantId;

    /** 用户 IP（LOGIN 必填；HEARTBEAT/CLOSE 可选，变化时刷新）。IPv4/IPv6 */
    private String userIp;

    /** 客户端版本号（LOGIN/HEARTBEAT 必填） */
    private String clientVersion;

    /** 客户端登录时间（会话唯一标识，必填） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime loginTime;

    /** 客户端关闭时间（仅 CLOSE） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime closeTime;

    /** 在线时长（秒），HEARTBEAT/CLOSE 携带，≥0 */
    private Long onlineDuration;

    /** 异常信息（CLOSE 可选，单条上限 8KB，超出截断） */
    private String exceptionInfo;

    /** 客户端上报时间（必填） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime reportTime;
}
