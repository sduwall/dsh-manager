package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * Centrifugo 实时推送通道配置（{@code dsh.centrifugo.*}）。
 *
 * <p>用途：管控端把插件 / 技能目录的变更（尤其下架）发到 Centrifugo 的公共频道，
 * 桌面客户端订阅该频道后立即刷新本地市场目录。Centrifugo 只是中间消息总线：
 * 不保存业务数据、不参与鉴权决策；客户端订阅凭证由本服务签发，服务端发布用 API Key。
 *
 * <p>凭据（api-key / hmac-secret）以环境变量作为冷启动兜底；运行时权威值在通用配置表
 * （tbl_dict 的 centrifugoApiKey / centrifugoHmacSecret 等），由 CentrifugoCredentialService 读取。
 * 任一凭据缺失时整条通道自动降级为 no-op，管理端写操作照常成功，客户端靠启动拉取 + 定时刷新兜底。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "dsh.centrifugo")
public class CentrifugoProperties {

    /** 是否启用实时通道；关闭后只依赖客户端定时兜底。 */
    private boolean enabled = true;

    /** 服务端发布地址（Centrifugo HTTP API）。 */
    private String url = "http://127.0.0.1:8000";

    /** 下发给客户端的 WebSocket 连接地址。 */
    private String clientUrl = "ws://127.0.0.1:8000/connection/websocket";

    /** API Key 的启动兜底值（环境变量 DSH_CENTRIFUGO_API_KEY）。 */
    private String apiKey = "";

    /** HMAC secret 的启动兜底值（环境变量 DSH_CENTRIFUGO_HMAC_SECRET）。 */
    private String hmacSecret = "";

    /** 上一把 HMAC secret 的启动兜底值；运行时以通用配置为准。 */
    private String previousHmacSecret = "";

    /** 上一把 HMAC secret 的失效时间（Unix 秒）兜底值。 */
    private long previousHmacValidUntil = 0L;

    /** 目录变更频道。客户端 token 的 channels claim 与此保持一致。 */
    private String channel = "dsh:capability:catalog";

    /** 允许连接 Centrifugo 的 WebSocket 来源（桌面端 Tauri 协议 + 本地 dev server）。 */
    private java.util.List<String> allowedOrigins = new java.util.ArrayList<>(java.util.List.of(
            "http://tauri.localhost", "https://tauri.localhost", "tauri://localhost",
            "http://localhost:1420", "http://127.0.0.1:1420"));

    /** 客户端连接 token 有效期；过期后客户端自动重新领取。 */
    private Duration tokenTtl = Duration.ofHours(12);

    /** HMAC 轮换后旧密钥继续验签的重叠期。 */
    private Duration hmacRotationOverlap = Duration.ofHours(24);

    /** 生成给 Centrifugo 的配置文件路径；为空时不生成（保持手工管理配置）。 */
    private String configFile = "runtime/centrifugo/config.json";

    /** 配置文件巡检周期：检测通用配置里的密钥变化并原地重写。 */
    private Duration configWriteInterval = Duration.ofSeconds(5);

    /** 发布 HTTP 超时，避免 Centrifugo 不可用时拖慢管理端请求。 */
    private Duration timeout = Duration.ofSeconds(3);

    /** 静态部分是否齐备；密钥是否齐备由 CentrifugoService 结合运行时密钥源判断。 */
    public boolean isConfigured() {
        return enabled && StringUtils.hasText(url) && StringUtils.hasText(channel);
    }
}
