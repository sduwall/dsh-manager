package com.dsh.manager.service.push;

import com.dsh.manager.config.CentrifugoProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 把运行时密钥写成 Centrifugo 配置文件。
 *
 * <p>Centrifugo 以 {@code --watch-config-file} 启动，配置内容变化后在**同一进程内**重建 App，
 * 因此不需要手工重启容器。这里刻意原地覆写文件（不用临时文件 + rename），
 * 保证 Docker bind mount 跟踪的是同一个 inode，容器内能立即看到变化。
 *
 * <p>HMAC 轮换时自动把「上一把密钥」写进 {@code hmac_previous_secret_key}，并给出重叠期；
 * 重叠期内旧 token 仍可重连，不会因签发方先切换而被批量踢下线。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CentrifugoConfigWriter {

    private final CentrifugoProperties props;
    private final CentrifugoSecretProvider secrets;
    private final ObjectMapper objectMapper;

    /** 上一次成功写入的当前 HMAC，用于在运营未手填 previous 时自动构造重叠期。 */
    private volatile String lastHmacSecret = "";

    @PostConstruct
    public void init() {
        readLastHmacFromExistingFile();
        writeOnce();
    }

    @Scheduled(fixedDelayString = "#{@centrifugoProperties.configWriteInterval.toMillis()}",
            initialDelayString = "2000")
    public void scheduledWrite() {
        writeOnce();
    }

    /** 巡检并按需重写配置；返回是否真的写入。测试可直接调用。 */
    public synchronized boolean writeOnce() {
        if (!props.isEnabled() || !StringUtils.hasText(props.getConfigFile())) {
            return false;
        }
        String apiKey = secrets.apiKey();
        String hmac = secrets.hmacSecret();
        if (!StringUtils.hasText(apiKey) || !StringUtils.hasText(hmac)) {
            log.debug("[Centrifugo] 密钥未就绪，跳过写配置文件");
            return false;
        }

        Rotation rotation = resolveRotation(hmac);
        String json = buildJson(apiKey, hmac, rotation);

        try {
            Path path = Paths.get(props.getConfigFile());
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String existing = Files.exists(path) ? Files.readString(path, StandardCharsets.UTF_8) : null;
            if (json.equals(existing)) {
                lastHmacSecret = hmac;
                return false;
            }
            // 原地覆写：bind mount 绑定的是 inode，原子替换会让容器内继续看到旧内容。
            Files.writeString(path, json, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            lastHmacSecret = hmac;
            log.info("[Centrifugo] 配置已更新（HMAC{}重叠期，API key 已同步）",
                    rotation.previousSecret == null ? "无" : "含");
            return true;
        } catch (Exception e) {
            log.warn("[Centrifugo] 写配置文件失败 path={} err={}", props.getConfigFile(), e.getMessage());
            return false;
        }
    }

    private Rotation resolveRotation(String currentHmac) {
        String explicitPrevious = secrets.previousHmacSecret();
        long explicitUntil = secrets.previousHmacValidUntil();
        if (StringUtils.hasText(explicitPrevious)) {
            return explicitUntil > 0 ? new Rotation(explicitPrevious.trim(), explicitUntil) : Rotation.none();
        }
        String last = lastHmacSecret;
        if (StringUtils.hasText(last) && !last.equals(currentHmac)) {
            long seconds = Math.max(60, props.getHmacRotationOverlap().toSeconds());
            long until = Instant.now().getEpochSecond() + seconds;
            return new Rotation(last, until);
        }
        return Rotation.none();
    }

    private String buildJson(String apiKey, String hmac, Rotation rotation) {
        ObjectNode root = objectMapper.createObjectNode();
        ObjectNode client = root.putObject("client");
        ObjectNode token = client.putObject("token");
        token.put("hmac_secret_key", hmac);
        if (rotation.previousSecret != null && rotation.validUntil > Instant.now().getEpochSecond()) {
            token.put("hmac_previous_secret_key", rotation.previousSecret);
            token.put("hmac_previous_secret_key_valid_until", rotation.validUntil);
        }
        // 桌面端 WebSocket 来源；Tauri 自定义协议 + 本地 dev server。
        ArrayNode origins = client.putArray("allowed_origins");
        for (String origin : props.getAllowedOrigins()) {
            if (StringUtils.hasText(origin)) {
                origins.add(origin.trim());
            }
        }
        root.putObject("http_api").put("key", apiKey);

        // Centrifugo 把 channel 里第一个冒号前的部分当作 namespace。目录频道
        // 形如 dsh:capability:catalog，通知频道形如 notices:all / notices:u:<sub>，
        // 每个出现过的 namespace 都必须显式声明，否则携带 channels claim 的连接
        // 会因 "unknown channel"(102) 订阅失败、publish 也会被拒——实时推送静默失效。
        String catalogNamespace = namespaceOf(props.getChannel());
        Set<String> namespaces = new LinkedHashSet<>();
        if (catalogNamespace != null) {
            namespaces.add(catalogNamespace);
        }
        namespaces.add(CentrifugoService.NOTICE_NAMESPACE);
        ObjectNode channelNode = root.putObject("channel");
        ArrayNode namespaceArray = channelNode.putArray("namespaces");
        for (String name : namespaces) {
            ObjectNode ns = namespaceArray.addObject();
            ns.put("name", name);
            ns.put("allow_subscribe_for_client", true);
            // 开启 presence，运维面板的「在线连接」tab 才能查到订阅客户端（/api/presence）。
            // 目录频道每客户端一条订阅，规模可控；不开则 /api/presence 报 108 not available。
            ns.put("presence", true);
        }
        if (catalogNamespace == null) {
            // 无 namespace 的频道也要允许已登录客户端订阅。
            ObjectNode withoutNs = channelNode.putObject("without_namespace");
            withoutNs.put("allow_subscribe_for_client", true);
            withoutNs.put("presence", true);
        }
        try {
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException("序列化 Centrifugo 配置失败", e);
        }
    }

    /** 取 channel 的 namespace（第一个冒号前的部分）；无冒号返回 null。 */
    private static String namespaceOf(String channel) {
        if (!StringUtils.hasText(channel)) {
            return null;
        }
        int idx = channel.indexOf(':');
        String ns = idx > 0 ? channel.substring(0, idx) : "";
        return ns.isEmpty() ? null : ns;
    }

    /** 启动时复用已有配置里的当前 HMAC，避免重启 dsh-manager 后丢失轮换上下文。 */
    private void readLastHmacFromExistingFile() {
        if (!StringUtils.hasText(props.getConfigFile())) {
            return;
        }
        try {
            Path path = Paths.get(props.getConfigFile());
            if (!Files.isRegularFile(path)) {
                return;
            }
            JsonNode root = objectMapper.readTree(Files.readAllBytes(path));
            JsonNode hmac = root.at("/client/token/hmac_secret_key");
            if (hmac.isTextual()) {
                lastHmacSecret = hmac.asText();
            }
        } catch (Exception e) {
            log.warn("[Centrifugo] 读取已有配置失败(忽略，按首次写入处理), err={}", e.getMessage());
        }
    }

    private record Rotation(String previousSecret, long validUntil) {
        static Rotation none() {
            return new Rotation(null, 0L);
        }
    }
}
