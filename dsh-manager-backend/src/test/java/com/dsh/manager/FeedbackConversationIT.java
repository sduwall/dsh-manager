package com.dsh.manager;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 【反馈会话页】端到端集成测试：回复流水 / 用户聚合 / 用户会话时间线。
 *
 * <p>覆盖单元测试无法验证的部分：真实 MySQL 5.7 上三条 SQL 的可执行性
 * （JOIN 别名、only_full_group_by 的 GROUP BY、LIMIT、时间正序）、
 * 关键词过滤、以及 MockMvc 的路由与 JSON 契约。
 *
 * <p>注意：submit 经 IdentityOverride 把 userId 强制覆盖为 token sub（it-admin-sub），
 * 因此聚合与时间线都按该 sub 验证，与真实链路一致。
 *
 * <p>运行：{@code mvn -Pit test}
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("it")
@Transactional
class FeedbackConversationIT {

    private static final String ADMIN_TOKEN = ItOidcTestSupport.IT_ADMIN_TOKEN;
    private static final String ADMIN_SUB = "it-admin-sub";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    /** 直连数据库造残留行（模拟主表重建后 ID 复用），验证查询侧的不变式过滤。 */
    @Autowired
    private JdbcTemplate jdbc;

    private JsonNode postJson(String path, String body) throws Exception {
        MvcResult result = mockMvc.perform(post(path)
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body == null ? "{}" : body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    @Test
    void replyFlowKeywordFilter() throws Exception {
        long id1 = submit("fbA", "fp-flow-1");
        long id2 = submit("fbB", "fp-flow-2");
        reply(id1, "replyA");
        reply(id2, "replyB");

        JsonNode data = postJson("/api/v1/client/feedback/reply-flow", "{\"page\":1,\"size\":20}");
        JsonNode records = data.get("list");
        assertThat(data.get("total").asInt()).isGreaterThanOrEqualTo(4);
        assertThat(records.size()).isGreaterThanOrEqualTo(4);
        JsonNode first = records.get(0);
        assertThat(first.has("feedbackId")).isTrue();
        assertThat(first.has("statusLabel")).isTrue();
        assertThat(first.has("rating")).isTrue();
        assertThat(first.get("senderType").asText()).isIn("USER", "ADMIN", "SYSTEM");

        // 按回复内容关键词过滤：返回的消息都含「replyA」（不依赖绝对条数，避免历史数据干扰）
        JsonNode filtered = postJson("/api/v1/client/feedback/reply-flow",
                "{\"page\":1,\"size\":20,\"replyKeyword\":\"replyA\"}");
        assertThat(filtered.get("total").asInt()).isGreaterThanOrEqualTo(1);
        for (JsonNode row : filtered.get("list")) {
            assertThat(row.get("content").asText()).contains("replyA");
        }

        // 按消息类型过滤：只看 ADMIN
        JsonNode admins = postJson("/api/v1/client/feedback/reply-flow",
                "{\"page\":1,\"size\":20,\"senderType\":\"ADMIN\"}");
        for (JsonNode row : admins.get("list")) {
            assertThat(row.get("senderType").asText()).isEqualTo("ADMIN");
        }
    }

    @Test
    void userAggregation() throws Exception {
        long id1 = submit("agg1", "fp-agg-1");
        submit("agg2", "fp-agg-2");
        reply(id1, "aggReply");

        JsonNode data = postJson("/api/v1/client/feedback/users", "{\"page\":1,\"size\":50}");
        JsonNode target = null;
        for (JsonNode row : data.get("list")) {
            if (ADMIN_SUB.equals(row.path("userId").asText())) {
                target = row;
                break;
            }
        }
        assertThat(target).as("应能聚合到 token sub").isNotNull();
        assertThat(target.get("feedbackCount").asInt()).isGreaterThanOrEqualTo(2);
        assertThat(target.get("replyCount").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(target.has("lastTime")).isTrue();
    }

    @Test
    void userTimelineSorted() throws Exception {
        long id1 = submit("tl1", "fp-tl-1");
        long id2 = submit("tl2", "fp-tl-2");
        reply(id1, "tlReply1");
        reply(id2, "tlReply2");

        JsonNode messages = postJson("/api/v1/client/feedback/user-timeline?userId=" + ADMIN_SUB, null);
        assertThat(messages.isArray()).isTrue();
        long feedbackCount = 0;
        long replyCount = 0;
        String prev = null;
        for (JsonNode msg : messages) {
            assertThat(msg.has("feedbackId")).isTrue();
            if ("FEEDBACK".equals(msg.get("kind").asText())) {
                feedbackCount++;
            } else {
                replyCount++;
            }
            String t = msg.path("createTime").asText();
            if (prev != null) {
                assertThat(t.compareTo(prev) >= 0).as("时间线必须正序: %s >= %s", t, prev).isTrue();
            }
            prev = t;
        }
        assertThat(feedbackCount).isGreaterThanOrEqualTo(2);
        assertThat(replyCount).isGreaterThanOrEqualTo(2);
    }

    @Test
    void newFieldsSubmitAndFilter() throws Exception {
        // 提交带反馈类型/严重程度/模块定位（ASCII 避免 Windows GBK 编译损坏）
        String body = "{\"rating\":2,\"content\":\"blank screen\",\"source\":\"CLIENT\","
                + "\"feedbackType\":\"ISSUE\",\"severity\":\"MAJOR\",\"modulePath\":\"workspace/chat\","
                + "\"fingerprint\":\"fp-v26-fields\"}";
        JsonNode submitted = postJson("/api/v1/client/feedback/submit", body);
        long id = submitted.get("id").asLong();
        assertThat(id).isGreaterThan(0);

        // 详情应回显三字段 + 文案
        JsonNode detail = postJson("/api/v1/client/feedback/detail/" + id, null);
        assertThat(detail.get("feedbackType").asText()).isEqualTo("ISSUE");
        // 中文文案在 Windows mvn 测试编译下会被 GBK 损坏，这里只验非空（文案精确值由枚举单测覆盖）
        assertThat(detail.get("feedbackTypeLabel").asText()).isNotEmpty();
        assertThat(detail.get("severity").asText()).isEqualTo("MAJOR");
        assertThat(detail.get("severityLabel").asText()).isNotEmpty();
        assertThat(detail.get("modulePath").asText()).isEqualTo("workspace/chat");
        assertThat(detail.has("attachments")).isTrue();

        // 按反馈类型/严重程度筛选，应能命中该条
        JsonNode filtered = postJson("/api/v1/client/feedback/list",
                "{\"page\":1,\"size\":20,\"feedbackType\":\"ISSUE\",\"severity\":\"MAJOR\"}");
        boolean found = false;
        for (JsonNode row : filtered.get("list")) {
            if (row.get("id").asLong() == id) found = true;
        }
        assertThat(found).as("按 feedbackType+severity 筛选应命中刚提交的反馈").isTrue();
    }

    /**
     * 回归：残留回复行不得错挂到新反馈上。
     *
     * <p>背景：反馈主表被删除重建后自增归 1，而对话流表 tbl_feedback_reply 用
     * {@code CREATE TABLE IF NOT EXISTS} 不重建、旧行留存。新反馈复用旧 ID 时，
     * 历史回复行会被当成它的回复 —— 曾在管控端表现为「集成测试管理员自动回复了
     * 真实用户反馈」。查询侧以「回复时间不早于所属反馈创建时间」的不变式挡住该情况，
     * 本用例锁定该行为，防止将来被改回去。
     */
    @Test
    void staleReplyRowNotAttachedToNewFeedback() throws Exception {
        long id = submit("stale-guard", "fp-stale-guard");
        // 造一条「早于该反馈」的残留行：模拟主表重建后 ID 复用留下的旧行
        jdbc.update("INSERT INTO tbl_feedback_reply "
                        + "(feedback_id, sender_type, sender_id, sender_name, dsh_content, create_time) "
                        + "VALUES (?, 'ADMIN', 'it-admin-sub', '集成测试管理员', 'stale-row', "
                        + "DATE_SUB(NOW(), INTERVAL 1 DAY))",
                id);

        // 详情与回复流都不应出现这条早于反馈的残留行
        JsonNode detail = postJson("/api/v1/client/feedback/detail/" + id, null);
        assertThat(detail.get("replies").isArray()).isTrue();
        for (JsonNode row : detail.get("replies")) {
            assertThat(row.get("content").asText())
                    .as("早于反馈创建时间的残留行不得出现在对话流中")
                    .isNotEqualTo("stale-row");
        }

        JsonNode flow = postJson("/api/v1/client/feedback/reply-flow",
                "{\"page\":1,\"size\":50,\"replyKeyword\":\"stale-row\"}");
        assertThat(flow.get("total").asInt())
                .as("回复流水不得命中早于反馈创建时间的残留行")
                .isZero();
    }

    private long submit(String content, String fingerprint) throws Exception {
        String body = String.format(
                "{\"rating\":4,\"content\":\"%s\",\"source\":\"CLIENT\",\"fingerprint\":\"%s\"}",
                content, fingerprint);
        JsonNode data = postJson("/api/v1/client/feedback/submit", body);
        return data.get("id").asLong();
    }

    private void reply(long id, String content) throws Exception {
        postJson("/api/v1/client/feedback/reply/" + id,
                "{\"content\":\"" + content + "\"}");
    }
}
