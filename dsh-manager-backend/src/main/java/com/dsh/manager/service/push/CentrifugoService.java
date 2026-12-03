package com.dsh.manager.service.push;

import com.dsh.manager.config.CentrifugoProperties;
import com.dsh.manager.domain.dto.CatalogChangeEvent;
import com.dsh.manager.domain.vo.CapabilityPushTokenVO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Centrifugo 中间通道：服务端发布 + 客户端 token 签发。
 *
 * <p>设计边界：
 * <ul>
 *   <li>发布失败只记 WARN，不回滚、不阻塞管控端保存——客户端还有启动拉取与定时兜底；</li>
 *   <li>客户端 token 用与 Centrifugo {@code client.token.hmac_secret_key} 相同的密钥签 HS256，
 *       channels claim 决定它只能订阅目录变更频道；</li>
 *   <li>token 里放 OIDC sub 作为 user id，便于 Centrifugo 日志/限流按用户维度观察。</li>
 * </ul>
 */
@Slf4j
@Service
public class CentrifugoService {

    /**
     * 通知频道 namespace。频道格式统一为 {@code notices:<目标>}：
     * <ul>
     *   <li>{@code notices:all}：全员公告；</li>
     *   <li>{@code notices:u:<sub>}：发给某个账号；</li>
     *   <li>{@code notices:c:<clientId>}：发给某台客户端。</li>
     * </ul>
     * namespace 必须在 Centrifugo 配置里显式声明，否则带该 claim 的连接
     * 会以 102 unknown channel 订阅失败、publish 也会被拒——链路静默失效。
     */
    public static final String NOTICE_NAMESPACE = "notices";

    public static final String NOTICE_ALL_CHANNEL = NOTICE_NAMESPACE + ":all";

    public static String noticeUserChannel(String sub) {
        return NOTICE_NAMESPACE + ":u:" + sub;
    }

    public static String noticeClientChannel(String clientId) {
        return NOTICE_NAMESPACE + ":c:" + clientId;
    }

    private final CentrifugoProperties props;
    private final CentrifugoSecretProvider secrets;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;

    /** 生产构造：密钥从通用配置 + 环境变量解析，轮换后立即生效。 */
    @Autowired
    public CentrifugoService(CentrifugoProperties props, CentrifugoSecretProvider secrets,
                             ObjectMapper objectMapper) {
        this(props, secrets, objectMapper, defaultRestTemplate(props));
    }

    /** 测试注入点：业务构造走默认超时 RestTemplate，单测可替换 mock。 */
    CentrifugoService(CentrifugoProperties props, CentrifugoSecretProvider secrets,
                      ObjectMapper objectMapper, RestTemplate restTemplate) {
        this.props = props;
        this.secrets = secrets;
        this.objectMapper = objectMapper;
        this.restTemplate = restTemplate;
    }

    /** 兼容测试/本地无 DB 场景：只用启动配置作为固定密钥源。 */
    CentrifugoService(CentrifugoProperties props, ObjectMapper objectMapper, RestTemplate restTemplate) {
        this(props, new CentrifugoSecretProvider() {
            @Override
            public String apiKey() {
                return props.getApiKey();
            }

            @Override
            public String hmacSecret() {
                return props.getHmacSecret();
            }

            @Override
            public String previousHmacSecret() {
                return props.getPreviousHmacSecret();
            }

            @Override
            public long previousHmacValidUntil() {
                return props.getPreviousHmacValidUntil();
            }
        }, objectMapper, restTemplate);
    }

    private static RestTemplate defaultRestTemplate(CentrifugoProperties props) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        int timeout = (int) Math.max(1, props.getTimeout().toMillis());
        factory.setConnectTimeout(timeout);
        factory.setReadTimeout(timeout);
        return new RestTemplate(factory);
    }

    // ===== 运维面板：复用 API Key 调 /api/* 做观测与手动干预 =====
    // 这些接口由管控端 BFF 调用并做权限校验，前端拿不到 API Key。
    // 返回原始 JsonNode 由 Controller 映射成 DTO，避免把 Centrifugo 报文结构泄漏给前端。

    /** 节点概览：连接数、用户数、频道数等。 */
    public JsonNode serverInfo() {
        return callApi("/info", null);
    }

    /** 频道列表：包含每个频道的订阅数。 */
    public JsonNode channels() {
        return callApi("/channels", null);
    }

    /** 指定频道的在线成员。 */
    public JsonNode presence(String channel) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("channel", channel);
        return callApi("/presence", body);
    }

    /** 手动向频道发布消息。 */
    public JsonNode publish(String channel, Map<String, Object> data) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("channel", channel);
        body.put("data", data);
        return callApi("/publish", body);
    }

    /**
     * 断开指定客户端连接。Centrifugo 要求 user 必填、client 用于限定到单个连接，
     * 两者都传才能精确踢掉 presence 里看到的这一条连接。
     */
    public JsonNode disconnect(String user, String client) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("user", user);
        body.put("client", client);
        return callApi("/disconnect", body);
    }

    /**
     * 调 Centrifugo server API；未配置凭据返回 null，调用失败返回 null 并记 WARN。
     *
     * <p>运维面板不参与业务主流程，任何失败都返回 null 由 Controller 转成空结果，
     * 不抛异常污染管理端请求。
     */
    private JsonNode callApi(String path, Map<String, Object> body) {
        if (!configured()) {
            log.debug("[Centrifugo] 通道未配置，跳过运维 API {}", path);
            return null;
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        headers.set("X-API-Key", secrets.apiKey());
        String url = props.getUrl().replaceAll("/+$", "") + "/api" + path;
        String payload;
        try {
            payload = body == null ? "{}" : objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化 Centrifugo 运维请求失败", e);
        }
        try {
            String resp = restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<>(payload, headers), String.class).getBody();
            return resp == null ? null : objectMapper.readTree(resp);
        } catch (Exception e) {
            log.warn("[Centrifugo] 运维 API 调用失败 path={} err={}", path, e.getMessage());
            return null;
        }
    }

    /** 发布一条目录变更事件；未配置或发布失败都不影响主流程。 */
    public void publishCatalogChange(CatalogChangeEvent event) {
        if (!configured()) {
            log.debug("[Centrifugo] 通道未配置，跳过发布 event={}", event);
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("channel", props.getChannel());
        body.put("data", event);
        // 用业务事件标识做幂等键：同一变更重放时 Centrifugo 按 channel + key 去重。
        body.put("idempotency_key", event.getCapCode() + ":" + event.getEventType() + ":" + event.getEventTime());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        headers.set("X-API-Key", secrets.apiKey());
        String url = props.getUrl().replaceAll("/+$", "") + "/api/publish";
        try {
            restTemplate.exchange(url, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
        } catch (Exception e) {
            // 中间层可用性不能反向污染管理端写操作；定时兜底负责最终一致。
            log.warn("[Centrifugo] 发布目录变更失败 url={} channel={} event={} err={}",
                    url, props.getChannel(), event, e.getMessage());
        }
    }

    /** 为当前登录用户签发连接 token；未配置时返回 enabled=false。兼容无客户端信息的旧调用。 */
    public CapabilityPushTokenVO issueToken(String subject) {
        return issueToken(subject, "", "", "");
    }

    /**
     * 为当前登录用户签发连接 token，并把用户展示名、客户端信息与网络身份写入 {@code info} claim。
     *
     * <p>Centrifugo 会把 {@code info} 原样透传到 {@code /api/presence} 的 {@code conn_info}，
     * 管控端在线连接列表据此显示「谁 + 哪个客户端 + 哪台机器」，便于精确管理。字段刻意带前缀，
     * 避免与 Centrifugo 保留字段冲突。
     */
    public CapabilityPushTokenVO issueToken(String subject, String userName,
                                             String clientName, String clientVersion) {
        return issueToken(subject, userName, clientName, clientVersion, "", "");
    }

    /**
     * 完整版：在四参基础上追加客户端 IP 与 MAC（均由客户端上报，服务端不臆测）。
     * IP 取客户端本机非回环 IPv4（局域网场景可定位机器）；MAC 取物理网卡地址。
     */
    public CapabilityPushTokenVO issueToken(String subject, String userName,
                                             String clientName, String clientVersion,
                                             String clientIp, String clientMac) {
        return issueToken(subject, userName, clientName, clientVersion, clientIp, clientMac, "", "");
    }

    /**
     * 最完整版：在六参基础上追加客户端当前 profile 与工作台码，用于运维精确识别运行上下文。
     * 工作台码空串表示客户端处于普通 profile 模式（未套用工作台隔离层）。
     */
    public CapabilityPushTokenVO issueToken(String subject, String userName,
                                             String clientName, String clientVersion,
                                             String clientIp, String clientMac,
                                             String clientProfile, String clientWorkspace) {
        return issueToken(subject, userName, clientName, clientVersion, clientIp, clientMac,
                clientProfile, clientWorkspace, "");
    }

    /**
     * 最完整版：在八参基础上追加客户端 clientId（MAC 优先、回退设备 ID），
     * 用于签发「本机通知」频道 {@code notices:c:<clientId>} 的订阅权。
     */
    public CapabilityPushTokenVO issueToken(String subject, String userName,
                                             String clientName, String clientVersion,
                                             String clientIp, String clientMac,
                                             String clientProfile, String clientWorkspace,
                                             String clientId) {
        if (!configured()) {
            return CapabilityPushTokenVO.builder().enabled(false).build();
        }
        long now = Instant.now().getEpochSecond();
        long exp = now + Math.max(60, props.getTokenTtl().toSeconds());

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", subject == null || subject.isBlank() ? "anonymous" : subject);
        payload.put("iat", now);
        payload.put("exp", exp);
        // 连接即自动订阅这些频道；客户端侧不再发 subscribe 请求，减少一次握手往返。
        // 三条通知频道按「谁能读」精确下发：全员公告给所有人，个人通知只给本人，
        // 客户端定向通知只给这台机器（clientId 由客户端自报，仅用于路由，不参与鉴权）。
        List<String> channels = new ArrayList<>();
        channels.add(props.getChannel());
        channels.add(NOTICE_ALL_CHANNEL);
        if (StringUtils.hasText(subject) && !"anonymous".equals(subject)) {
            channels.add(noticeUserChannel(subject));
        }
        String clientKey = StringUtils.hasText(clientId) ? clientId : clientMac;
        if (StringUtils.hasText(clientKey)) {
            channels.add(noticeClientChannel(clientKey));
        }
        payload.put("channels", channels);
        // 用户与客户端信息随 token 透传到 presence；空值不写入，避免无意义的空串字段。
        Map<String, Object> info = new LinkedHashMap<>();
        if (StringUtils.hasText(userName)) info.put("user_name", userName);
        if (StringUtils.hasText(clientName)) info.put("client_name", clientName);
        if (StringUtils.hasText(clientVersion)) info.put("client_version", clientVersion);
        if (StringUtils.hasText(clientIp)) info.put("client_ip", clientIp);
        if (StringUtils.hasText(clientMac)) info.put("client_mac", clientMac);
        if (StringUtils.hasText(clientProfile)) info.put("client_profile", clientProfile);
        if (StringUtils.hasText(clientWorkspace)) info.put("client_workspace", clientWorkspace);
        if (!info.isEmpty()) payload.put("info", info);

        String token = sign(header, payload);
        return CapabilityPushTokenVO.builder()
                .enabled(true)
                .url(props.getClientUrl())
                .token(token)
                .channel(props.getChannel())
                .expiresAt(exp * 1000L)
                .build();
    }

    /** 静态开关 + 运行时密钥都齐备才真正启用通道。 */
    private boolean configured() {
        return props.isConfigured()
                && StringUtils.hasText(secrets.apiKey())
                && StringUtils.hasText(secrets.hmacSecret());
    }

    private String sign(Map<String, Object> header, Map<String, Object> payload) {
        String encodedHeader = base64Url(writeJson(header));
        String encodedPayload = base64Url(writeJson(payload));
        String signingInput = encodedHeader + "." + encodedPayload;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secrets.hmacSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return signingInput + "." + base64Url(mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("签发 Centrifugo token 失败", e);
        }
    }

    private byte[] writeJson(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsBytes(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化 Centrifugo token 失败", e);
        }
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
