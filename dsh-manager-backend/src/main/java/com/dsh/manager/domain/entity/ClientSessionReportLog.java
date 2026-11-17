package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端上报明细日志实体（对应 {@code tbl_client_session_report_log}）。
 *
 * <p>追加表，每次上报（LOGIN/HEARTBEAT/CLOSE）及服务端事件（TIMEOUT 异常超时 / SUPERSEDED 新会话接续）均追加一条流水。
 * 主键 {@code (id, create_time)}，按 {@code create_time} 月度 RANGE 分区。
 * 插入时 create_time / server_time 由 DB 默认值填充。
 */
@Data
@TableName("tbl_client_session_report_log")
public class ClientSessionReportLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sessionId;
    private String reportType;
    private String clientId;

    /** 上报携带的 API Key（落库记录，用于审计/追溯） */
    private String apiKey;

    private String userId;
    private String userName;
    private String department;
    private String tenantId;
    private String userIp;
    private String clientVersion;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime loginTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime closeTime;

    private Long onlineDuration;
    private String exceptionInfo;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime reportTime;

    /** 服务端接收时间（毫秒精度），与 report_time 对比发现上报延迟/时钟偏移。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss.SSS", timezone = "Asia/Shanghai")
    private LocalDateTime serverTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;
}
