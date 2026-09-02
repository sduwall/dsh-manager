package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 单条埋点事件（Segment 协议）。
 *
 * <p>{@code context} 存放公共设备/页面维度，{@code properties} 存放业务自定义维度；
 * 新增维度直接往 JSON 里追加字段即可，上报接口无需改动。
 */
@Data
public class TrackEventDTO {

    /** 客户端生成的 UUID，服务端据此做幂等（唯一索引 uk_msg_id） */
    @NotBlank(message = "messageId 不能为空")
    private String messageId;

    /** Segment 类型：track/page/identify/screen，缺省 track */
    private String type;

    /** 事件名 */
    @NotBlank(message = "event 不能为空")
    private String event;

    /** 应用标识，与 /v1/track/config 的 appId 对应 */
    private String appId;

    /** 登录用户 id（选填） */
    private String userId;

    /** 用户名称（选填） */
    private String userName;

    /** 租户 id（选填，空串表示全局共享） */
    private String tenantId;

    /** 租户名称（选填） */
    private String tenantName;

    /** 客户端机器标识（必填） */
    @NotBlank(message = "clientId 不能为空")
    private String clientId;

    /** 客户端 IP（必填；未传时由服务端从请求头兜底解析） */
    private String clientIp;

    /** 匿名标识，未登录时使用 */
    private String anonymousId;

    /** 事件发生时间（yyyy-MM-dd HH:mm:ss 或 ISO-8601，缺省取服务端当前时间） */
    private String timestamp;

    /** 公共上下文：设备/页面/版本等 */
    private JsonNode context;

    /** 业务自定义维度 */
    private JsonNode properties;
}
