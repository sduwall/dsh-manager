package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端变更操作的审计日志（对应 {@code tbl_audit_log}，只追加、不修改）。
 *
 * <p>与业务表分离：任何一次新增/修改/删除/上下架都会被 {@code AuditFilter} 记一条，
 * 记录「谁、从哪台机器、对什么、做了什么、结果如何」。写失败只打日志，绝不影响业务请求——
 * 审计是旁路，不是业务的一部分。
 */
@Data
@TableName("tbl_audit_log")
public class AuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 请求 id（同一请求的多条日志可关联；当前一端一请求，保留给后续扩展）。 */
    @TableField("trace_id")
    private String traceId;

    /** 模块原始标识（取 /api/v1/<segment>，如 plugin / recipe / workspace）。 */
    private String module;

    /** 模块中文名，便于直接展示。 */
    @TableField("module_label")
    private String moduleLabel;

    /** 动作标识：CREATE / UPDATE / DELETE / PUBLISH / UNPUBLISH / UPLOAD / REVIEW / OPERATE。 */
    private String action;

    @TableField("action_label")
    private String actionLabel;

    /** 目标类型（= 模块），如 PLUGIN / RECIPE。 */
    @TableField("target_type")
    private String targetType;

    /** 目标标识（尽量从路径参数/请求体里取，取不到留空）。 */
    @TableField("target_id")
    private String targetId;

    /** 目标摘要（如路径后半段），给管理员一眼看出改的是哪一条。 */
    @TableField("target_hint")
    private String targetHint;

    /** 操作人 OIDC sub；客户端操作留空。 */
    @TableField("operator_sub")
    private String operatorSub;

    @TableField("operator_name")
    private String operatorName;

    /** ADMIN / CLIENT / ANONYMOUS / SYSTEM。 */
    @TableField("actor_type")
    private String actorType;

    @TableField("client_ip")
    private String clientIp;

    @TableField("user_agent")
    private String userAgent;

    @TableField("request_method")
    private String requestMethod;

    @TableField("request_uri")
    private String requestUri;

    /** 请求体（已脱敏、截断）；文件上传等不记录正文。 */
    @TableField("request_body")
    private String requestBody;

    @TableField("query_string")
    private String queryString;

    /** SUCCESS / FAIL。 */
    private String result;

    @TableField("http_status")
    private Integer httpStatus;

    @TableField("error_message")
    private String errorMessage;

    @TableField("duration_ms")
    private Long durationMs;

    @TableField("create_time")
    private LocalDateTime createTime;
}
