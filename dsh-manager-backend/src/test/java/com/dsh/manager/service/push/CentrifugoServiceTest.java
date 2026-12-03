package com.dsh.manager.service.push;

import com.dsh.manager.config.CentrifugoProperties;
import com.dsh.manager.domain.dto.CatalogChangeEvent;
import com.dsh.manager.domain.vo.CapabilityPushTokenVO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CentrifugoServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private CentrifugoProperties props() {
        CentrifugoProperties p = new CentrifugoProperties();
        p.setEnabled(true);
        p.setUrl("http://127.0.0.1:8000");
        p.setClientUrl("ws://127.0.0.1:8000/connection/websocket");
        p.setApiKey("api-key");
        p.setHmacSecret("hmac-secret");
        p.setChannel("dsh:capability:catalog");
        p.setTokenTtl(Duration.ofHours(12));
        return p;
    }

    @Test
    void issueTokenSignsHs256AndLocksChannel() throws Exception {
        CentrifugoService service = new CentrifugoService(props(), mapper, new RestTemplate());

        CapabilityPushTokenVO vo = service.issueToken("u-123");

        assertTrue(vo.isEnabled());
        assertEquals("ws://127.0.0.1:8000/connection/websocket", vo.getUrl());
        assertEquals("dsh:capability:catalog", vo.getChannel());
        assertTrue(vo.getExpiresAt() > System.currentTimeMillis());

        String[] parts = vo.getToken().split("\\.");
        assertEquals(3, parts.length);
        JsonNode header = mapper.readTree(Base64.getUrlDecoder().decode(parts[0]));
        assertEquals("HS256", header.get("alg").asText());
        JsonNode payload = mapper.readTree(Base64.getUrlDecoder().decode(parts[1]));
        assertEquals("u-123", payload.get("sub").asText());
        assertEquals("dsh:capability:catalog", payload.get("channels").get(0).asText());

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("hmac-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expected = Base64.getUrlEncoder().withoutPadding().encodeToString(
                mac.doFinal((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII)));
        assertEquals(expected, parts[2]);
    }

    @Test
    void issueTokenEmbedsUserAndClientInfo() throws Exception {
        CentrifugoService service = new CentrifugoService(props(), mapper, new RestTemplate());

        CapabilityPushTokenVO vo = service.issueToken(
                "u-123", "张三", "wall-harness-desk", "1.2.3",
                "192.168.1.10", "8C:17:59:4C:D7:1D", "web", "team-a");

        String payloadPart = vo.getToken().split("\\.")[1];
        JsonNode payload = mapper.readTree(Base64.getUrlDecoder().decode(payloadPart));
        JsonNode info = payload.get("info");
        assertNotNull(info);
        assertEquals("张三", info.get("user_name").asText());
        assertEquals("wall-harness-desk", info.get("client_name").asText());
        assertEquals("1.2.3", info.get("client_version").asText());
        assertEquals("192.168.1.10", info.get("client_ip").asText());
        assertEquals("8C:17:59:4C:D7:1D", info.get("client_mac").asText());
        assertEquals("web", info.get("client_profile").asText());
        assertEquals("team-a", info.get("client_workspace").asText());
    }

    @Test
    void issueTokenGrantsNoticeChannelsForUserAndClient() throws Exception {
        CentrifugoService service = new CentrifugoService(props(), mapper, new RestTemplate());

        CapabilityPushTokenVO vo = service.issueToken(
                "u-123", "张三", "wall-harness-desk", "1.2.3",
                "192.168.1.10", "8C:17:59:4C:D7:1D", "web", "team-a", "client-abc");

        JsonNode channels = mapper.readTree(Base64.getUrlDecoder()
                .decode(vo.getToken().split("\\.")[1])).get("channels");
        List<String> names = new ArrayList<>();
        channels.forEach(node -> names.add(node.asText()));
        // 目录频道 + 全员公告 + 本人通知 + 本机通知；clientId 优先于 MAC。
        assertEquals(
                List.of("dsh:capability:catalog", "notices:all", "notices:u:u-123", "notices:c:client-abc"),
                names);
    }

    @Test
    void issueTokenFallsBackToMacForClientChannel() throws Exception {
        CentrifugoService service = new CentrifugoService(props(), mapper, new RestTemplate());

        CapabilityPushTokenVO vo = service.issueToken(
                "", "", "", "", "", "8C:17:59:4C:D7:1D", "", "");

        JsonNode channels = mapper.readTree(Base64.getUrlDecoder()
                .decode(vo.getToken().split("\\.")[1])).get("channels");
        List<String> names = new ArrayList<>();
        channels.forEach(node -> names.add(node.asText()));
        // 匿名连接只有目录频道 + 全员公告 + 本机（按 MAC）；没有个人频道。
        assertEquals(
                List.of("dsh:capability:catalog", "notices:all", "notices:c:8C:17:59:4C:D7:1D"),
                names);
    }

    @Test
    void issueTokenIgnoresBlankNetworkIdentity() throws Exception {
        CentrifugoService service = new CentrifugoService(props(), mapper, new RestTemplate());

        CapabilityPushTokenVO vo = service.issueToken("u-123", "张三", "", "", "  ", "");

        JsonNode info = mapper.readTree(Base64.getUrlDecoder()
                .decode(vo.getToken().split("\\.")[1])).get("info");
        assertNotNull(info);
        assertEquals("张三", info.get("user_name").asText());
        assertFalse(info.has("client_ip"));
        assertFalse(info.has("client_mac"));
        assertFalse(info.has("client_profile"));
        assertFalse(info.has("client_workspace"));
    }

    @Test
    void disabledChannelIsNoOp() {
        CentrifugoProperties p = props();
        p.setHmacSecret("");
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        CentrifugoService service = new CentrifugoService(p, mapper, restTemplate);

        assertFalse(service.issueToken("u-123").isEnabled());
        assertDoesNotThrow(() -> service.publishCatalogChange(CatalogChangeEvent.builder()
                .eventType(CatalogChangeEvent.OFFLINE).capCode("demo").build()));
        server.verify();
    }

    @Test
    void publishPostsOfflineEventWithApiKey() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("http://127.0.0.1:8000/api/publish"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-API-Key", "api-key"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("OFFLINE")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("dsh-demo")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        CentrifugoService service = new CentrifugoService(props(), mapper, restTemplate);

        service.publishCatalogChange(CatalogChangeEvent.builder()
                .eventType(CatalogChangeEvent.OFFLINE)
                .capCode("dsh-demo")
                .capType("PLUGIN")
                .version("1.2.3")
                .status(0)
                .eventTime(123L)
                .build());

        server.verify();
    }

    @Test
    void publishFailureDoesNotEscape() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("http://127.0.0.1:8000/api/publish"))
                .andRespond(request -> {
                    throw new org.springframework.web.client.ResourceAccessException("boom");
                });
        CentrifugoService service = new CentrifugoService(props(), mapper, restTemplate);

        assertDoesNotThrow(() -> service.publishCatalogChange(CatalogChangeEvent.builder()
                .eventType(CatalogChangeEvent.OFFLINE).capCode("dsh-demo").build()));
        server.verify();
    }

    @Test
    void serverInfoCallsApiInfoWithKey() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("http://127.0.0.1:8000/api/info"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-API-Key", "api-key"))
                .andRespond(withSuccess("{\"nodes\":[{\"num_clients\":3}]}", MediaType.APPLICATION_JSON));
        CentrifugoService service = new CentrifugoService(props(), mapper, restTemplate);

        JsonNode result = service.serverInfo();

        assertNotNull(result);
        assertEquals(3, result.get("nodes").get(0).get("num_clients").asInt());
        server.verify();
    }

    @Test
    void disconnectSendsBothUserAndClient() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo("http://127.0.0.1:8000/api/disconnect"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-API-Key", "api-key"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"user\":\"u-9\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"client\":\"c-9\"")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        CentrifugoService service = new CentrifugoService(props(), mapper, restTemplate);

        assertNotNull(service.disconnect("u-9", "c-9"));
        server.verify();
    }

    @Test
    void adminApiReturnsNullWhenMisconfigured() {
        CentrifugoProperties p = props();
        p.setHmacSecret("");
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        CentrifugoService service = new CentrifugoService(p, mapper, restTemplate);

        assertNull(service.serverInfo());
        assertNull(service.channels());
        assertNull(service.presence("dsh:capability:catalog"));
        server.verify();
    }
}
