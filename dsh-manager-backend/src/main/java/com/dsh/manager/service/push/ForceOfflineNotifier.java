package com.dsh.manager.service.push;

import com.dsh.manager.config.CentrifugoProperties;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 能力（插件/技能）被强制移除引用后的客户端下线通知。
 *
 * <p>两步，都是"尽力而为"，失败只记 WARN，绝不回滚管理端的删除动作：
 * <ol>
 *   <li>在目录变更频道广播 {@code CAPABILITY_FORCE_OFFLINE} 事件，事件里带受影响的
 *       profile / 工作台编码与原因——所有在线客户端都能收到，客户端按自身运行上下文决定是否退出；</li>
 *   <li>再按 Centrifugo presence 的 {@code conn_info} 精确断开在线连接：客户端正在运行的工作台
 *       命中受影响工作台，或客户端处于纯 profile 模式（未套用工作台）且 profile 命中。</li>
 * </ol>
 *
 * <p>只断"真正用到"这些工作台/配置的连接：同一 profile 下运行其它未受影响工作台的客户端
 * 不会被打断，避免误伤。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ForceOfflineNotifier {

    /** 与客户端约定的强制下线事件类型。 */
    public static final String EVENT_TYPE = "CAPABILITY_FORCE_OFFLINE";

    private final CentrifugoService centrifugoService;
    private final CentrifugoProperties props;

    /**
     * 广播强制下线事件并断开命中的在线连接。
     *
     * @return 实际断开的连接数；通道未配置时为 0
     */
    public int forceOffline(Collection<String> profileCodes, Collection<String> workspaceCodes,
                            String capCode, String reason) {
        Set<String> profiles = clean(profileCodes);
        Set<String> workspaces = clean(workspaceCodes);
        if (profiles.isEmpty() && workspaces.isEmpty()) {
            return 0;
        }
        broadcast(profiles, workspaces, capCode, reason);
        return disconnectMatches(profiles, workspaces);
    }

    private void broadcast(Set<String> profiles, Set<String> workspaces, String capCode, String reason) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", EVENT_TYPE);
        data.put("eventType", "FORCE_OFFLINE");
        data.put("capCode", capCode);
        data.put("profileCodes", new ArrayList<>(profiles));
        data.put("workspaceCodes", new ArrayList<>(workspaces));
        data.put("reason", StringUtils.hasText(reason) ? reason : "插件或技能已被管理员强制删除");
        data.put("eventTime", System.currentTimeMillis());
        try {
            centrifugoService.publish(props.getChannel(), data);
            log.info("[ForceOffline] 已广播下线事件 capCode={} profiles={} workspaces={}", capCode, profiles, workspaces);
        } catch (Exception e) {
            log.warn("[ForceOffline] 广播下线事件失败 capCode={} err={}", capCode, e.getMessage());
        }
    }

    private int disconnectMatches(Set<String> profiles, Set<String> workspaces) {
        JsonNode presence = null;
        try {
            presence = presenceOf(props.getChannel());
        } catch (Exception e) {
            log.warn("[ForceOffline] 读取在线连接失败 channel={} err={}", props.getChannel(), e.getMessage());
            return 0;
        }
        if (presence == null || !presence.isObject()) {
            return 0;
        }
        int kicked = 0;
        List<String> failed = new ArrayList<>();
        Iterator<Map.Entry<String, JsonNode>> it = presence.fields();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> entry = it.next();
            JsonNode value = entry.getValue();
            JsonNode connInfo = value.get("conn_info");
            String workspace = text(connInfo, "client_workspace");
            String profile = text(connInfo, "client_profile");
            boolean hit = StringUtils.hasText(workspace)
                    ? workspaces.contains(workspace)
                    // 纯 profile 模式（未套用工作台）：按 profile 判定，
                    // 否则删掉的插件还留在 profile 的 node_modules 里，客户端会继续加载
                    : StringUtils.hasText(profile) && profiles.contains(profile);
            if (!hit) {
                continue;
            }
            String user = text(value, "user");
            if (!StringUtils.hasText(user)) {
                continue;
            }
            try {
                centrifugoService.disconnect(user, entry.getKey());
                kicked++;
            } catch (Exception e) {
                failed.add(entry.getKey());
            }
        }
        if (!failed.isEmpty()) {
            log.warn("[ForceOffline] 部分连接断开失败 {}", failed);
        }
        return kicked;
    }

    /** Centrifugo 在线连接原始报文，v6 结果包在 result 下，这里兼容两种形态。 */
    private JsonNode presenceOf(String channel) {
        JsonNode root = centrifugoService.presence(channel);
        if (root == null || root.isNull()) {
            return null;
        }
        JsonNode result = root.get("result");
        JsonNode node = result != null && result.isObject() ? result : root;
        return node.get("presence");
    }

    private static Set<String> clean(Collection<String> values) {
        Set<String> result = new LinkedHashSet<>();
        if (values == null) {
            return result;
        }
        for (String v : values) {
            if (StringUtils.hasText(v)) {
                result.add(v.trim());
            }
        }
        return result;
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        return v != null && v.isTextual() ? v.asText() : "";
    }
}
