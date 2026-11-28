package com.dsh.manager;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 【设置 - 意见反馈 / 版本情况】端到端集成测试（*IT 后缀，需本机 MySQL + Redis，见 application-it.yml）。
 *
 * <p>进程内 MockMvc，不走网络层，覆盖单元测试无法覆盖的验收项：
 * <ul>
 *   <li>路由与 JSON 序列化（ApiResult 契约、VO 字段）</li>
 *   <li>版本号格式校验 40001、版本号重复 40901</li>
 *   <li>同 fingerprint 幂等回执</li>
 *   <li>Markdown 三类分节（新增功能/修复/其他变动）结构化下发 + 安全 HTML</li>
 *   <li>latest / NEW 标记计算（不落库，查询时推导）</li>
 *   <li>Redis 开启下 latest 缓存链路（真实 Redis，写后 evict）</li>
 * </ul>
 *
 * <p>运行：{@code mvn -Pit test}（表由 @Sql 重建，幂等；Redis 需可用）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("it")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
// 必须指定 BEFORE_TEST_CLASS：@Sql 默认是 BEFORE_TEST_METHOD（每个 @Test 前都重建表），
// 会把前序用例写入的数据清掉，导致 @Order(3) 重复版本号（1.0.0 被清 → 再创建反而成功，
// 40901 退化成 0）、@Order(9) 反馈列表（记录被清 → 查到 0 条）等依赖前序数据的用例失效。
@Sql(scripts = {
        "classpath:db/V4__create_release_note.sql",
        "classpath:db/V5__create_feedback.sql",
        // 反馈提交会写状态轨迹到对话流表（tbl_feedback_reply），不建表会 50001
        "classpath:db/V25__create_feedback_reply.sql",
        // 反馈表新增反馈类型/严重程度/模块定位三列（V26），缺列同样 50001
        "classpath:db/V26__feedback_type_severity_attachment.sql"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS,
// 显式指定 UTF-8：@Sql 的 encoding 为空时用「平台编码」，Windows 上是 GBK，
// 会把 UTF-8 脚本里的中文按 GBK 解码后写入库（数据变乱码、断言失败）。
        config = @SqlConfig(encoding = "UTF-8"))
class SettingsModuleIT {

    private static final String TOKEN = ItOidcTestSupport.IT_TOKEN;
    /** 反馈提交/列表需要 feedback:manage（隔离后管理员看全部），用带全部权限的令牌。 */
    private static final String ADMIN_TOKEN = ItOidcTestSupport.IT_ADMIN_TOKEN;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private String releaseCreateJson(String version, boolean publishNow, String contentMd) {
        return "{\"version\":\"" + version + "\",\"title\":\"集成测试版本\",\"contentMd\":\""
                + (contentMd == null ? "" : contentMd.replace("\n", "\\n")) + "\",\"publishNow\":" + publishNow + "}";
    }

    private String feedbackSubmitJson(Integer rating, String content, String fingerprint, String source) {
        StringBuilder b = new StringBuilder("{");
        if (rating != null) {
            b.append("\"rating\":").append(rating).append(",");
        }
        if (content != null) {
            b.append("\"content\":\"").append(content).append("\",");
        }
        if (fingerprint != null) {
            b.append("\"fingerprint\":\"").append(fingerprint).append("\",");
        }
        b.append("\"source\":\"").append(source == null ? "WEB" : source).append("\"}");
        return b.toString();
    }

    /**
     * 显式按 UTF-8 解码响应体。
     *
     * <p>MockHttpServletResponse 的 characterEncoding 默认是 ISO-8859-1（Servlet 规范默认值），
     * 而 Jackson 写 JSON 时虽用 UTF-8 编码字节，但 Content-Type 是 {@code application/json}
     * （不带 charset），不会回调 setCharacterEncoding，故 {@code getContentAsString()} 无参版
     * 会按 ISO-8859-1 解码，中文变成 "æ°å¢åè½"。真实 HTTP 客户端按 RFC 8259（JSON 默认
     * UTF-8）解析不受影响，因此这里是测试侧解码问题、不是生产缺陷。
     */
    private JsonNode body(MvcResult m) throws Exception {
        return objectMapper.readTree(m.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** 仅草稿时 latest 应为 null（latest 不落库，仅统计已发布版本）。 */
    @Test
    @Order(1)
    void 仅草稿时_latest返回null() throws Exception {
        mockMvc.perform(post("/api/v1/client/release/create")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(releaseCreateJson("0.9.0", false, "## 其他变动\n- 草稿内容")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("DRAFT"));

        MvcResult latest = mockMvc.perform(post("/api/v1/client/release/latest")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        assertThat(body(latest).path("data").isNull()).isTrue();
    }

    /** 发布版本后 latest / 列表标记正确，且 Markdown 三类分节结构化下发。 */
    @Test
    @Order(2)
    void 发布版本_latest与列表标记与分节正确() throws Exception {
        String md = "## 新增功能\n- 支持设置页意见反馈与版本情况\n- 新增五星评分\n\n"
                + "## 修复\n- 修复会话上报偶发丢失\n\n"
                + "## 其他变动\n- 优化首页加载性能";

        MvcResult created = mockMvc.perform(post("/api/v1/client/release/create")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(releaseCreateJson("1.0.0", true, md)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"))
                .andReturn();

        JsonNode createdData = body(created).path("data");
        // 三类分节：FEATURE -> FIX -> OTHER（固定顺序，空分节不返回）
        List<String> keys = new ArrayList<>();
        createdData.path("sections").forEach(s -> keys.add(s.path("key").asText()));
        assertThat(keys).containsExactly("FEATURE", "FIX", "OTHER");
        assertThat(createdData.path("sections").get(0).path("label").asText()).isEqualTo("新增功能");
        assertThat(createdData.path("sections").get(0).path("items").get(0).asText())
                .contains("意见反馈");
        // 安全 HTML（白名单构造，可直接 v-html）
        assertThat(createdData.path("contentHtml").asText())
                .contains("新增功能").contains("release-section-list");

        // latest
        MvcResult latest = mockMvc.perform(post("/api/v1/client/release/latest")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode latestData = body(latest).path("data");
        assertThat(latestData.path("version").asText()).isEqualTo("1.0.0");
        assertThat(latestData.path("latest").asBoolean()).isTrue();
        assertThat(latestData.path("newFlag").asBoolean()).isTrue();

        // 列表：默认仅已发布，第一条为最新
        MvcResult list = mockMvc.perform(post("/api/v1/client/release/list")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page\":1,\"size\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode listData = body(list).path("data");
        assertThat(listData.path("list").get(0).path("version").asText()).isEqualTo("1.0.0");
        assertThat(listData.path("list").get(0).path("latest").asBoolean()).isTrue();
        assertThat(listData.path("list").get(0).path("newFlag").asBoolean()).isTrue();
    }

    /** 重复版本号：DB 唯一索引仲裁，返回 40901（集群并发发布兜底）。 */
    @Test
    @Order(3)
    void 重复版本号_返回40901() throws Exception {
        mockMvc.perform(post("/api/v1/client/release/create")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(releaseCreateJson("1.0.0", true, "## 其他变动\n- 重复")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40901));
    }

    /** 版本号为空（仅非空校验，不再做格式限制）：返回 40001。 */
    @Test
    @Order(4)
    void 版本号为空_返回40001() throws Exception {
        mockMvc.perform(post("/api/v1/client/release/create")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(releaseCreateJson("", true, "## 其他变动\n- x")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40001));
    }

    /** 反馈提交：评分映射（5→超级赞）并落库。 */
    @Test
    @Order(5)
    void 反馈提交_评分映射与持久化() throws Exception {
        mockMvc.perform(post("/api/v1/client/feedback/submit")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .header("X-Forwarded-For", "10.0.0.5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(feedbackSubmitJson(5, "错过您的建议，我们可能失去优化机会！", "fp-it-5", "WEB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").exists());

        MvcResult list = mockMvc.perform(post("/api/v1/client/feedback/list")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page\":1,\"size\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode first = body(list).path("data").path("list").get(0);
        assertThat(first.path("ratingLabel").asText()).isEqualTo("超级赞");
        assertThat(first.path("content").asText()).contains("错过您的建议");
    }

    /** 同 fingerprint 窗口内重复提交：直接返回原记录（幂等，不重复落库）。 */
    @Test
    @Order(6)
    void 反馈幂等_同fingerprint返回原记录() throws Exception {
        MvcResult first = mockMvc.perform(post("/api/v1/client/feedback/submit")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .header("X-Forwarded-For", "10.0.0.6")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(feedbackSubmitJson(4, "满意但希望更快", "fp-it-6", "WEB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.duplicated").value(false))
                .andReturn();
        long id = body(first).path("data").path("id").asLong();

        MvcResult again = mockMvc.perform(post("/api/v1/client/feedback/submit")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .header("X-Forwarded-For", "10.0.0.6")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(feedbackSubmitJson(4, "满意但希望更快", "fp-it-6", "WEB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode againData = body(again).path("data");
        assertThat(againData.path("duplicated").asBoolean()).isTrue();
        assertThat(againData.path("id").asLong()).isEqualTo(id);
    }

    /** 缺评分：参数校验失败 40001。 */
    @Test
    @Order(8)
    void 反馈缺评分_返回40001() throws Exception {
        mockMvc.perform(post("/api/v1/client/feedback/submit")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .header("X-Forwarded-For", "10.0.0.8")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(feedbackSubmitJson(null, null, "fp-it-8", "WEB")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(40001));
    }

    /** 管理端反馈列表：返回已落库记录。 */
    @Test
    @Order(9)
    void 反馈列表管理端_返回已提交记录() throws Exception {
        MvcResult list = mockMvc.perform(post("/api/v1/client/feedback/list")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page\":1,\"size\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        assertThat(body(list).path("data").path("total").asLong()).isGreaterThanOrEqualTo(1L);
    }
}
