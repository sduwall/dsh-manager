package com.dsh.manager.controller.monitor;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.CentrifugoDisconnectRequest;
import com.dsh.manager.domain.dto.CentrifugoPublishRequest;
import com.dsh.manager.domain.vo.CentrifugoChannelsVO;
import com.dsh.manager.domain.vo.CentrifugoInfoVO;
import com.dsh.manager.domain.vo.CentrifugoPresenceVO;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.push.CentrifugoService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 实时通道运维接口：管控端自研面板，代理 Centrifugo server API。
 *
 * <p>API Key 只留在后端，前端零凭据；读操作需 {@code centrifugo:monitor}，
 * 写操作需更严格的 {@code centrifugo:manage}，且都要求是管控端 OIDC client。
 *
 * <p>Centrifugo 未配置或调用失败时返回 enabled=false 的空结果，不抛错、不阻塞。
 */
@RestController
@RequestMapping("/api/v1/centrifugo")
@RequiredArgsConstructor
public class CentrifugoController {

    private final CentrifugoService centrifugoService;
    private final AccessGuard accessGuard;

    /** 节点概览。 */
    @GetMapping("/info")
    public ApiResult<CentrifugoInfoVO> info() {
        accessGuard.requireConsole(Permission.CENTRIFUGO_MONITOR);
        return ApiResult.success(toInfo(centrifugoService.serverInfo()));
    }

    /** 频道列表（按订阅数倒序）。 */
    @GetMapping("/channels")
    public ApiResult<CentrifugoChannelsVO> channels() {
        accessGuard.requireConsole(Permission.CENTRIFUGO_MONITOR);
        return ApiResult.success(toChannels(centrifugoService.channels()));
    }

    /** 指定频道在线连接。 */
    @GetMapping("/presence")
    public ApiResult<CentrifugoPresenceVO> presence(@RequestParam String channel) {
        accessGuard.requireConsole(Permission.CENTRIFUGO_MONITOR);
        return ApiResult.success(toPresence(channel, centrifugoService.presence(channel)));
    }

    /** 手动发布消息（有副作用，独立权限）。 */
    @PostMapping("/publish")
    public ApiResult<Void> publish(@Valid @RequestBody CentrifugoPublishRequest req) {
        accessGuard.requireConsole(Permission.CENTRIFUGO_MANAGE);
        centrifugoService.publish(req.getChannel(), req.getData());
        return ApiResult.success(null);
    }

    /** 断开连接（有副作用，独立权限）。 */
    @PostMapping("/disconnect")
    public ApiResult<Void> disconnect(@Valid @RequestBody CentrifugoDisconnectRequest req) {
        accessGuard.requireConsole(Permission.CENTRIFUGO_MANAGE);
        centrifugoService.disconnect(req.getUser(), req.getClient());
        return ApiResult.success(null);
    }

    // ===== JsonNode -> VO 映射，兼容 Centrifugo 标准 json.Marshal 的 snake_case 字段 =====

    private CentrifugoInfoVO toInfo(JsonNode root) {
        JsonNode result = unwrap(root);
        if (result == null) {
            return CentrifugoInfoVO.builder().enabled(false).build();
        }
        List<CentrifugoInfoVO.Node> nodes = new ArrayList<>();
        long clients = 0, users = 0, channels = 0;
        JsonNode nodesNode = result.get("nodes");
        if (nodesNode != null && nodesNode.isArray()) {
            for (JsonNode n : nodesNode) {
                long nc = longField(n, "num_clients");
                long nu = longField(n, "num_users");
                long nch = longField(n, "num_channels");
                clients += nc;
                users += nu;
                channels += nch;
                nodes.add(CentrifugoInfoVO.Node.builder()
                        .name(textField(n, "name"))
                        .version(textField(n, "version"))
                        .numClients(nc)
                        .numUsers(nu)
                        .numChannels(nch)
                        .uptime(longField(n, "uptime"))
                        .build());
            }
        }
        return CentrifugoInfoVO.builder()
                .enabled(true)
                .nodeCount(nodes.size())
                .numClients(clients)
                .numUsers(users)
                .numChannels(channels)
                .nodes(nodes)
                .build();
    }

    private CentrifugoChannelsVO toChannels(JsonNode root) {
        JsonNode result = unwrap(root);
        if (result == null) {
            return CentrifugoChannelsVO.builder().enabled(false).build();
        }
        List<CentrifugoChannelsVO.Channel> list = new ArrayList<>();
        JsonNode channelsNode = result.get("channels");
        if (channelsNode != null && channelsNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = channelsNode.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                list.add(CentrifugoChannelsVO.Channel.builder()
                        .name(e.getKey())
                        .numClients(longField(e.getValue(), "num_clients"))
                        .build());
            }
        }
        list.sort(Comparator.comparingLong(CentrifugoChannelsVO.Channel::getNumClients).reversed());
        return CentrifugoChannelsVO.builder()
                .enabled(true)
                .total(list.size())
                .channels(list)
                .build();
    }

    private CentrifugoPresenceVO toPresence(String channel, JsonNode root) {
        JsonNode result = unwrap(root);
        if (result == null) {
            return CentrifugoPresenceVO.builder().enabled(false).channel(channel).build();
        }
        List<CentrifugoPresenceVO.Client> clients = new ArrayList<>();
        JsonNode presenceNode = result.get("presence");
        if (presenceNode != null && presenceNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = presenceNode.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                // key 即 client ID；user 在 value 的 user 字段。
                // 用户展示名与客户端信息在 token 的 info claim 里，Centrifugo 透传为 conn_info。
                JsonNode connInfo = e.getValue().get("conn_info");
                clients.add(CentrifugoPresenceVO.Client.builder()
                        .client(e.getKey())
                        .user(textField(e.getValue(), "user"))
                        .userName(textField(connInfo, "user_name"))
                        .clientName(textField(connInfo, "client_name"))
                        .clientVersion(textField(connInfo, "client_version"))
                        .clientIp(textField(connInfo, "client_ip"))
                        .clientMac(textField(connInfo, "client_mac"))
                        .clientProfile(textField(connInfo, "client_profile"))
                        .clientWorkspace(textField(connInfo, "client_workspace"))
                        .build());
            }
        }
        return CentrifugoPresenceVO.builder()
                .enabled(true)
                .channel(channel)
                .total(clients.size())
                .clients(clients)
                .build();
    }

    /** Centrifugo v6 新式 /api 路由把结果包在 result 下；兼容旧式直接返回的报文。 */
    private static JsonNode unwrap(JsonNode root) {
        if (root == null || root.isNull()) {
            return null;
        }
        JsonNode result = root.get("result");
        return result != null && result.isObject() ? result : root;
    }

    private static long longField(JsonNode node, String name) {
        JsonNode v = node == null ? null : node.get(name);
        return v != null && v.isNumber() ? v.asLong() : 0L;
    }

    private static String textField(JsonNode node, String name) {
        JsonNode v = node == null ? null : node.get(name);
        return v != null && v.isTextual() ? v.asText() : "";
    }
}
