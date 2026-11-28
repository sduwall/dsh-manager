package com.dsh.manager;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 端到端集成测试（*IT 后缀，需本机 MySQL + Redis，见 application-it.yml）。
 *
 * <p>覆盖：LOGIN → HEARTBEAT → CLOSE 全链路、共享 Token 鉴权、在线监控查询、会话明细时序、版本分布、异常追踪。
 * 运行方式：{@code mvn -Pit test}（需先执行 external_docs/sql 中 DDL 创建测试库与表，本测试通过 @Sql 重建表）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("it")
@Sql(scripts = {
        "classpath:db/V1__create_client_session_report.sql",
        "classpath:db/V2__create_client_session_report_log.sql"
},
// 显式指定 UTF-8：@Sql 的 encoding 为空时用「平台编码」，Windows 上是 GBK，
// 会把 UTF-8 脚本里的中文按 GBK 解码后写入库（数据变乱码、断言失败）。
        config = @SqlConfig(encoding = "UTF-8"))
class ReportFlowIT {

    /** 共享鉴权 Token（与 application-it.yml 中 security.auth.token 一致） */
    private static final String TOKEN = ItOidcTestSupport.IT_TOKEN;
    /** 上报携带的 apiKey（仅作上报信息字段落库审计，不参与鉴权） */
    private static final String API_KEY = "ak-test-001";
    private static final String CLIENT_ID = "AA-BB-CC-DD-EE-01";
    private static final String LOGIN_TIME = "2026-08-20 09:00:00";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private String report(String type, String time, String onlineDuration, String closeTime) throws Exception {
        StringBuilder json = new StringBuilder("{");
        json.append("\"reportType\":\"").append(type).append("\",");
        json.append("\"clientId\":\"").append(CLIENT_ID).append("\",");
        json.append("\"apiKey\":\"").append(API_KEY).append("\",");
        json.append("\"userId\":\"u-it-1\",");
        json.append("\"userName\":\"集成测试用户\",");
        json.append("\"department\":\"测试部\",");
        json.append("\"tenantId\":\"t-it\",");
        json.append("\"clientVersion\":\"1.2.0\",");
        json.append("\"loginTime\":\"").append(LOGIN_TIME).append("\",");
        json.append("\"reportTime\":\"").append(time).append("\"");
        if (closeTime != null) {
            json.append(",\"closeTime\":\"").append(closeTime).append("\"");
        }
        if (onlineDuration != null) {
            json.append(",\"onlineDuration\":").append(onlineDuration);
        }
        if ("LOGIN".equals(type)) {
            json.append(",\"userIp\":\"192.168.1.100\"");
        }
        json.append("}");
        return json.toString();
    }

    @Test
    void login_heartbeat_close_全链路() throws Exception {
        // LOGIN
        mockMvc.perform(post("/api/v1/client/session/report")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(report("LOGIN", "2026-08-20 09:00:00", "0", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 在线列表应包含该会话
        mockMvc.perform(get("/api/v1/client/session/query/online")
                        .header("Authorization", "Bearer " + TOKEN)
                        .param("clientId", CLIENT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1));

        // HEARTBEAT
        mockMvc.perform(post("/api/v1/client/session/report")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(report("HEARTBEAT", "2026-08-20 09:05:00", "300", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // CLOSE
        mockMvc.perform(post("/api/v1/client/session/report")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(report("CLOSE", "2026-08-20 09:10:00", "600", "2026-08-20 09:10:00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 会话详情：状态应为 CLOSED
        MvcResult detail = mockMvc.perform(get("/api/v1/client/session/query/{clientId}/{loginTime}", CLIENT_ID, "2026-08-20 09:00:00")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("CLOSED"))
                .andReturn();
        JsonNode detailNode = objectMapper.readTree(detail.getResponse().getContentAsString());
        assertThat(detailNode.path("data").path("onlineDuration").asLong()).isEqualTo(600L);

        // 上报时序：LOGIN/HEARTBEAT/CLOSE 三条
        mockMvc.perform(get("/api/v1/client/session/query/{clientId}/{loginTime}/timeline", CLIENT_ID, "2026-08-20 09:00:00")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(3));

        // 版本分布统计（契约 6.3：data.list）
        mockMvc.perform(get("/api/v1/client/stats/version")
                        .header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list[0].clientVersion").value("1.2.0"));
    }

    @Test
    void 鉴权失败_返回40101() throws Exception {
        mockMvc.perform(get("/api/v1/client/session/query/online"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    void 参数非法_返回40001() throws Exception {
        mockMvc.perform(post("/api/v1/client/session/report")
                        .header("Authorization", "Bearer " + TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reportType\":\"LOGIN\",\"clientId\":\"x\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40001));
    }
}
