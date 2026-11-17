package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端会话主表实体（对应 {@code tbl_client_session_report}）。
 *
 * <p>支撑实时监控与统计，按生命周期 upsert（{@code client_id + login_time} 唯一）。
 */
@Data
@TableName("tbl_client_session_report")
public class ClientSessionReport {

    @TableId(type = IdType.AUTO)
    private Long id;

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

    /** 会话状态：ONLINE/CLOSED/TIMEOUT(异常超时)/SUPERSEDED(被新会话接续)（status 为内部保留字，列名加 dsh_ 前缀） */
    @TableField("dsh_status")
    private String status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime lastHeartbeatTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime reportTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
