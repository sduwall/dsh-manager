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
import java.util.Base64;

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
