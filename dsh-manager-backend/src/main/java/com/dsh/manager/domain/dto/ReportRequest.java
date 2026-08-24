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

    /**
     * 客户端唯一标识（必填）：客户端硬件 MAC 地址，保证硬件 ID 唯一。
     * 支持 {@code AA:BB:CC:DD:EE:FF} / {@code AA-BB-CC-DD-EE-FF} / {@code AABBCCDDEEFF}。
     */
    private String clientId;

    /** API Key（客户端上报信息字段，落库审计/追溯；不参与鉴权，可不填） */
    private String apiKey;

    /** 用户 ID（可选） */
    private String userId;

    /** 用户名（可选） */
    private String userName;

    /** 部门（可选） */
    private String department;

    /** 租户 ID（可选） */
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

    /**
     * 在线时长（秒），可选，≥0。
     *
     * <p>仅当 {@code client.report.online-duration-source=CLIENT} 时生效（前向兼容旧客户端）；
     * 默认 SERVER 模式下服务端按 loginTime 与端点时间计算，本字段被忽略。
     */
    private Long onlineDuration;

    /** 异常信息（CLOSE 可选，单条上限 8KB，超出截断） */
    private String exceptionInfo;

    /** 客户端上报时间（必填） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime reportTime;
}
