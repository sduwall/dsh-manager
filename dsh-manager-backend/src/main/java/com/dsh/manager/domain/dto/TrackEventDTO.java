package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 单条埋点事件（Segment 协议）。
 *
 * <p>顶层字段为公共维度；业务维度统一放进 {@code entryDetail}（原 properties）。
 * 事件名统一用 {@code entryKey}（原 event）；幂等键 {@code messageId} 不再作为顶层字段，
 * 而是必须写在 {@code entryDetail.messageId} 内，服务端据此做幂等（唯一索引 uk_msg_id）。
 *
 * <p>新增业务维度直接往 {@code entryDetail} 追加 JSON 字段即可，上报接口无需改动。
 */
@Data
public class TrackEventDTO {

    /** Segment 类型：track/page/identify/screen，缺省 track */
    private String type;

    /** 事件名（原 event），如 user_feedback / plugin_market_install ... */
    @NotBlank(message = "entryKey 不能为空")
    @JsonProperty("entry_key")
    private String entryKey;

    /** 应用标识，与 /v1/track/config 的 appId 对应 */
    private String appId;

    /** 用户 ID：服务端一律用 OIDC token 的 sub 覆盖，客户端传值不生效 */
    private String userId;

    /** 用户名：服务端一律用 OIDC token 的展示名覆盖，客户端传值不生效 */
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

    /** 业务自定义维度（原 properties）；必须包含 messageId 字段作为幂等键 */
    @JsonProperty("entry_detail")
    private JsonNode entryDetail;
}
