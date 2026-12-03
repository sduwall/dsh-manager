package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 审计日志出参。 */
@Data
public class AuditLogVO {

    private Long id;
    private String traceId;
    private String module;
    private String moduleLabel;
    private String action;
    private String actionLabel;
    private String targetType;
    private String targetId;
    private String targetHint;
    private String operatorSub;
    private String operatorName;
    private String actorType;
    private String clientIp;
    private String userAgent;
    private String requestMethod;
    private String requestUri;
    private String requestBody;
    private String queryString;
    private String result;
    private Integer httpStatus;
    private String errorMessage;
    private Long durationMs;
    private LocalDateTime createTime;
}
