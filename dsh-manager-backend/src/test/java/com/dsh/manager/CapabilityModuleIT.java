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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 【插件与技能分析】端到端集成测试（*IT 后缀，需本机 MySQL + Redis，见 application-it.yml）。
 *
 * <p>覆盖 8 个端点的契约：总览/ TOP10 / 安装趋势 / 使用趋势 / 安装分布 / 明细 / 单条明细 / 租户，
 * 并验证 by-name 未命中的 1001。表由 {@code @Sql} 重建（幂等），鉴权沿用 Bearer Token。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("it")
@Sql(scripts = {
        // V9 是早期建表快照，只含初代列；其后的列/索引演进必须按版本顺序补齐到基线，
        // 否则当前 mapper 写入会报 Unknown column（cap_name / cap_source / package_spec /
        // registry_url / install_duration_ms / client_mac 等），安装/调用事件整条上报 50001。
        "classpath:db/V9__create_capability.sql",
        "classpath:db/V18__client_usage_profile.sql",
        "classpath:db/V27__capability_stat_date_generated_column.sql",
        "classpath:db/V28__client_usage_client_mac.sql",
        "classpath:db/V53__local_capability_share.sql",
        "classpath:db/V55__install_event_meta.sql",
        "classpath:db/V10__init_capability_sample.sql"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS,
        // 显式指定 UTF-8：@Sql 的 encoding 为空时用「平台编码」，Windows 上是 GBK，
        // 会把 UTF-8 脚本里的中文按 GBK 解码后写入库（样本数据变乱码、断言失败）。
        config = @SqlConfig(encoding = "UTF-8"))
class CapabilityModuleIT {

    private static final String TOKEN = ItOidcTestSupport.IT_TOKEN;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private JsonNode body(MvcResult m) throws Exception {
        return objectMapper.readTree(m.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** 带鉴权发起 GET，参数成对传入（key, value, key, value ...）。 */
    private MvcResult call(String path, String... params) throws Exception {
        MockHttpServletRequestBuilder b = get(path).header("Authorization", "Bearer " + TOKEN)
                .contentType(MediaType.APPLICATION_JSON);
        for (int i = 0; i < params.length; i += 2) {
            b = b.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(b).andExpect(status().isOk()).andReturn();
    }

    /** 带鉴权发起 POST（JSON 体），返回结果。 */
    private MvcResult postJson(String path, Object bodyObj) throws Exception {
        String json = objectMapper.writeValueAsString(bodyObj);
        MockHttpServletRequestBuilder b = post(path).header("Authorization", "Bearer " + TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(json);
        return mockMvc.perform(b).andExpect(status().isOk()).andReturn();
    }

    @Test
    void 总览_指标卡与环比() throws Exception {
        JsonNode data = body(call("/api/v1/capability/overview", "type", "PLUGIN")).path("data");
        assertThat(data.path("code").asInt()).isEqualTo(0);
        assertThat(data.path("type").asText()).isEqualTo("PLUGIN");
        // count = 窗口内「有效」能力项数（存在用户已安装成功且未卸载），会随周期变化，不再是目录总数
        assertThat(data.path("count").asInt()).isGreaterThanOrEqualTo(0);
        assertThat(data.path("installCount").asLong()).isGreaterThan(0);
        assertThat(data.path("invokeCount").asLong()).isGreaterThan(0);
        // 窗口内无安装时 useRatio 为 null（区别于"装了但全部失败"的 0）
        if (data.path("useRatio").isNumber()) {
            assertThat(data.path("useRatio").asDouble()).isBetween(0.0, 100.0);
        }
    }

    @Test
    void TOP10_按调用次数降序且rank从1() throws Exception {
        JsonNode data = body(call("/api/v1/capability/top", "type", "PLUGIN", "metric", "invokeCount")).path("data");
        assertThat(data.path("metric").asText()).isEqualTo("invokeCount");
        JsonNode items = data.path("items");
        assertThat(items.size()).isEqualTo(10);
        assertThat(items.get(0).path("rank").asInt()).isEqualTo(1);
        long prev = Long.MAX_VALUE;
        for (JsonNode it : items) {
            long v = it.path("invokeCount").asLong();
            assertThat(v).isLessThanOrEqualTo(prev);
            prev = v;
        }
    }

    @Test
    void TOP10_按用户数降序() throws Exception {
        JsonNode data = body(call("/api/v1/capability/top", "type", "PLUGIN", "metric", "userCount")).path("data");
        assertThat(data.path("metric").asText()).isEqualTo("userCount");
        JsonNode items = data.path("items");
        assertThat(items.size()).isEqualTo(10);
        long prev = Long.MAX_VALUE;
        for (JsonNode it : items) {
            long v = it.path("userCount").asLong();
            assertThat(v).isLessThanOrEqualTo(prev);
            prev = v;
        }
    }

    @Test
    void 安装趋势_默认7日含数量与增长率() throws Exception {
        JsonNode data = body(call("/api/v1/capability/trend/install", "type", "PLUGIN")).path("data");
        assertThat(data.path("metric").asText()).isEqualTo("installGrowth");
        JsonNode items = data.path("items");
        assertThat(items.size()).isEqualTo(7);
        for (JsonNode it : items) {
            assertThat(it.path("date").asText()).isNotEmpty();
            assertThat(it.path("installCount").isNumber()).isTrue();
            // 前一日安装数为 0 时无法计算增长率，后端返回 null（前端显示「新增」）
            assertThat(it.path("installGrowth").isNull() || it.path("installGrowth").isNumber()).isTrue();
        }
        assertThat(items.get(0).path("installGrowth").isNumber()).isTrue();
    }

    @Test
    void 使用趋势_双轴调用与用户数() throws Exception {
        JsonNode data = body(call("/api/v1/capability/trend/invoke", "type", "PLUGIN")).path("data");
        JsonNode items = data.path("items");
        assertThat(items.size()).isEqualTo(7);
        for (JsonNode it : items) {
            assertThat(it.path("invokeCount").isNumber()).isTrue();
            assertThat(it.path("userCount").isNumber()).isTrue();
        }
    }

    @Test
    void 安装分布_INSTALL_DIST_六区间() throws Exception {
        JsonNode data = body(call("/api/v1/capability/distribution", "type", "PLUGIN", "metric", "INSTALL_DIST")).path("data");
        assertThat(data.path("metric").asText()).isEqualTo("INSTALL_DIST");
        JsonNode buckets = data.path("buckets");
        assertThat(buckets.size()).isEqualTo(6);
        assertThat(buckets.get(0).path("label").asText()).isEqualTo("0-5 个");
    }

    @Test
    void 安装分布_INSTALL_TREND_按日30点() throws Exception {
        JsonNode data = body(call("/api/v1/capability/distribution", "type", "PLUGIN", "metric", "INSTALL_TREND", "rangeDays", "30")).path("data");
        assertThat(data.path("metric").asText()).isEqualTo("INSTALL_TREND");
        JsonNode buckets = data.path("buckets");
        assertThat(buckets.size()).isEqualTo(30);
        assertThat(buckets.get(0).path("label").asText()).contains("-");
    }

    @Test
    void 明细_分页与列() throws Exception {
        JsonNode data = body(call("/api/v1/capability/detail", "type", "PLUGIN", "page", "1", "size", "20")).path("data");
        assertThat(data.path("total").asLong()).isGreaterThanOrEqualTo(12L);
        assertThat(data.path("list").size()).isGreaterThanOrEqualTo(12);
        // 窗口内无安装的能力项 useRatio 为 null，不能强断言为数字
        assertThat(data.path("list").get(0).path("name").asText()).isNotEmpty();
    }

    @Test
    void 单条明细_命中含每日趋势() throws Exception {
        JsonNode data = body(call("/api/v1/capability/detail/by-name", "type", "PLUGIN", "name", "安全扫描")).path("data");
        assertThat(data.path("name").asText()).isEqualTo("安全扫描");
        assertThat(data.path("daily").size()).isEqualTo(7);
        assertThat(data.path("recentActiveTime").asText()).isNotEmpty();
        assertThat(data.path("description").asText()).isNotEmpty();
    }

    @Test
    void 单条明细_未命中返回1001() throws Exception {
        JsonNode root = body(call("/api/v1/capability/detail/by-name", "type", "PLUGIN", "name", "不存在X"));
        assertThat(root.path("code").asInt()).isEqualTo(1001);
    }

    @Test
    void 租户下拉_首项为全部租户() throws Exception {
        JsonNode list = body(call("/api/v1/capability/tenants")).path("data").path("list");
        assertThat(list.size()).isEqualTo(3);
        assertThat(list.get(0).path("id").asText()).isEmpty();
        assertThat(list.get(0).path("name").asText()).isEqualTo("全部租户");
    }

    // ===================== 客户端上传接口（安装/调用/在用快照） =====================

    @Test
    void 上传安装事件_注册并成功() throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("capCode", "cap-x-upload-01");
        m.put("capKind", "PLUGIN");
        m.put("capName", "上传测试插件");
        m.put("installAction", 1);
        m.put("installStatus", 1);
        m.put("clientId", "client-upload-1");
        m.put("clientIp", "10.20.0.9");
        JsonNode r = body(postJson("/api/v1/capability/upload/install", m));
        assertThat(r.path("code").asInt()).isEqualTo(0);
        // 上传后该能力应在目录中可见（by-name 命中）
        JsonNode info = body(call("/api/v1/capability/detail/by-name", "type", "PLUGIN", "name", "上传测试插件")).path("data");
        assertThat(info.path("name").asText()).isEqualTo("上传测试插件");
    }

    @Test
    void 上传调用事件_成功() throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("capCode", "cap-x-upload-01");
        m.put("capKind", "PLUGIN");
        m.put("invokeStatus", 1);
        m.put("durationMs", 123);
        m.put("clientId", "client-upload-1");
        m.put("clientIp", "10.20.0.9");
        JsonNode r = body(postJson("/api/v1/capability/upload/invoke", m));
        assertThat(r.path("code").asInt()).isEqualTo(0);
    }

    @Test
    void 上传在用快照_成功() throws Exception {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("capCode", "cap-x-upload-01");
        item.put("capKind", "PLUGIN");
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("clientId", "client-upload-1");
        u.put("clientIp", "10.20.0.9");
        u.put("items", List.of(item));
        JsonNode r = body(postJson("/api/v1/capability/upload/used", u));
        assertThat(r.path("code").asInt()).isEqualTo(0);
    }

    @Test
    void 上传调用中快照_成功() throws Exception {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("capCode", "cap-x-upload-01");
        item.put("capKind", "PLUGIN");
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("clientId", "client-upload-1");
        u.put("clientIp", "10.20.0.9");
        u.put("items", List.of(item));
        JsonNode r = body(postJson("/api/v1/capability/upload/called", u));
        assertThat(r.path("code").asInt()).isEqualTo(0);
    }

    @Test
    void 上传安装事件_SKILL_注册并成功() throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("capCode", "cap-x-skill-upload-01");
        m.put("capKind", "SKILL");
        m.put("capName", "上传测试技能");
        m.put("capVersion", "1.2.3");
        m.put("installAction", 1);
        m.put("installStatus", 1);
        m.put("clientId", "client-skill-1");
        m.put("clientIp", "10.20.0.10");
        JsonNode r = body(postJson("/api/v1/capability/upload/install", m));
        assertThat(r.path("code").asInt()).isEqualTo(0);
        // 上传后该技能应在技能目录中可见（type=SKILL by-name 命中，验证路由到 tbl_skill_*）
        JsonNode info = body(call("/api/v1/capability/detail/by-name", "type", "SKILL", "name", "上传测试技能")).path("data");
        assertThat(info.path("name").asText()).isEqualTo("上传测试技能");
        assertThat(info.path("type").asText()).isEqualTo("SKILL");
    }

    @Test
    void 上传调用事件_SKILL_成功() throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("capCode", "cap-x-skill-upload-01");
        m.put("capKind", "SKILL");
        m.put("invokeStatus", 1);
        m.put("durationMs", 77);
        m.put("clientId", "client-skill-1");
        m.put("clientIp", "10.20.0.10");
        JsonNode r = body(postJson("/api/v1/capability/upload/invoke", m));
        assertThat(r.path("code").asInt()).isEqualTo(0);
    }

    @Test
    void 上传_缺clientId_返回1002() throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("capCode", "cap-x-upload-02");
        m.put("capKind", "PLUGIN");
        m.put("clientIp", "10.20.0.9");
        JsonNode r = body(postJson("/api/v1/capability/upload/install", m));
        assertThat(r.path("code").asInt()).isEqualTo(1002);
    }

    @Test
    void 上传_缺clientIp_返回1002() throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("capCode", "cap-x-upload-02");
        m.put("capKind", "PLUGIN");
        m.put("clientId", "client-upload-2");
        JsonNode r = body(postJson("/api/v1/capability/upload/invoke", m));
        assertThat(r.path("code").asInt()).isEqualTo(1002);
    }
}
