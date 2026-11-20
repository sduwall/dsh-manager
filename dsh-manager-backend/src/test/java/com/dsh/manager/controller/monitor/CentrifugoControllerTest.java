package com.dsh.manager.controller.monitor;

import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.push.CentrifugoService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 验证 Controller 对 Centrifugo v6 新式 /api 响应的解析：
 * 结果包在 result 下、字段为 snake_case，且失败降级 enabled=false。
 */
class CentrifugoControllerTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private CentrifugoService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(CentrifugoService.class);
        AccessGuard guard = mock(AccessGuard.class);
        // requireConsole 返回 null 即可，Controller 不使用其返回值
        when(guard.requireConsole(anyString())).thenReturn(null);
        mockMvc = MockMvcBuilders.standaloneSetup(new CentrifugoController(service, guard)).build();
    }

    @Test
    void infoUnwrapsResultAndSumsNodes() throws Exception {
        JsonNode resp = mapper.readTree("{\"result\":{\"nodes\":["
                + "{\"name\":\"n1\",\"version\":\"6.10.3\",\"num_clients\":3,\"num_users\":2,\"num_channels\":1,\"uptime\":10},"
                + "{\"name\":\"n2\",\"version\":\"6.10.3\",\"num_clients\":4,\"num_users\":3,\"num_channels\":2,\"uptime\":20}]}}");
        when(service.serverInfo()).thenReturn(resp);

        mockMvc.perform(get("/api/v1/centrifugo/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.nodeCount").value(2))
                .andExpect(jsonPath("$.data.numClients").value(7))
                .andExpect(jsonPath("$.data.numUsers").value(5))
                .andExpect(jsonPath("$.data.numChannels").value(3));
    }

    @Test
    void channelsUnwrapsResultAndSortsByClientsDesc() throws Exception {
        JsonNode resp = mapper.readTree("{\"result\":{\"channels\":{"
                + "\"dsh:a\":{\"num_clients\":1},"
                + "\"dsh:b\":{\"num_clients\":5}}}}");
        when(service.channels()).thenReturn(resp);

        mockMvc.perform(get("/api/v1/centrifugo/channels"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.channels[0].name").value("dsh:b"))
                .andExpect(jsonPath("$.data.channels[0].numClients").value(5));
    }

    @Test
    void degradedWhenServiceReturnsNull() throws Exception {
        when(service.serverInfo()).thenReturn(null);

        mockMvc.perform(get("/api/v1/centrifugo/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
    }
}
