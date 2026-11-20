package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 客户端领取 Centrifugo 订阅凭证的响应。
 *
 * <p>enabled=false 表示服务端未配置凭据，客户端跳过实时订阅、只保留定时兜底。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CapabilityPushTokenVO {

    private boolean enabled;

    /** WebSocket 连接地址（含 /connection/websocket）。 */
    private String url;

    /** HS256 连接 token，包含 channels claim。 */
    private String token;

    /** 实际订阅频道，与服务端发布频道一致。 */
    private String channel;

    /** token 到期时间（epoch 毫秒）。 */
    private long expiresAt;
}
