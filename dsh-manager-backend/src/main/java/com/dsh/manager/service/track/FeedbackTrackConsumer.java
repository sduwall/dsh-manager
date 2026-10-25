package com.dsh.manager.service.track;

import com.dsh.manager.config.TrackProperties;
import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.entity.TrackEvent;
import com.dsh.manager.domain.enums.FeedbackIssueType;
import com.dsh.manager.domain.enums.FeedbackSource;
import com.dsh.manager.domain.enums.FeedbackStatus;
import com.dsh.manager.domain.enums.RatingLevel;
import com.dsh.manager.repository.FeedbackMapper;
import com.dsh.manager.repository.TrackConsumerOffsetMapper;
import com.dsh.manager.repository.TrackEventMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 用户反馈业务消费任务：增量消费原始埋点明细，解析后写回既有反馈表 {@code tbl_feedback}。
 *
 * <p>不为反馈埋点单独建表，解析结果与 {@code /client/feedback/submit} 落的是同一张表，
 * 反馈列表/详情/统计接口完全复用。
 *
 * <p>幂等复用反馈表已有的 {@code uk_fingerprint}：直接把埋点 {@code messageId} 写入
 * {@code fingerprint}，重放同一条埋点会被唯一索引静默忽略，无需为反馈表新增列。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FeedbackTrackConsumer {

    /** 位点名，与 tbl_track_consumer_offset.consumer_name 对应 */
    public static final String CONSUMER_NAME = "feedback_collect";

    /** 反馈提交事件名（entry_key） */
    private static final String EVENT_SUBMIT = "user_feedback";
    private static final List<String> EVENTS = List.of(EVENT_SUBMIT);

    /** 与 FeedbackService.submit 保持一致的字段长度上限 */
    private static final int MAX_CONTENT = 500;
    private static final int MAX_CONTACT = 64;
    private static final int MAX_CLIENT_VERSION = 64;
    private static final int MAX_ENV_INFO = 1000;
    private static final int MAX_DEPARTMENT = 128;

    /** 埋点链路无登录操作人，统一记为该值 */
    private static final String OPERATOR = "track";

    private final TrackEventMapper trackEventMapper;
    private final TrackConsumerOffsetMapper offsetMapper;
    private final FeedbackMapper feedbackMapper;
    private final ObjectMapper objectMapper;
    private final TrackProperties trackProperties;

    /**
     * 消费一轮：连续拉取若干批直至无新数据或达到单次调度上限。
     *
     * @return 本轮消费的事件条数
     */
    public int consume() {
        Long offset = offsetMapper.selectOffset(CONSUMER_NAME);
        long lastReadId = offset == null ? 0L : offset;
        int batchSize = trackProperties.getConsumeBatchSize();
        int maxLoops = trackProperties.getConsumeMaxLoops();
        int total = 0;

        for (int i = 0; i < maxLoops; i++) {
            List<TrackEvent> rows = trackEventMapper.selectAfterId(lastReadId, EVENTS, batchSize);
            if (rows.isEmpty()) {
                break;
            }
            rows.forEach(this::writeBack);
            lastReadId = rows.get(rows.size() - 1).getId();
            offsetMapper.upsertOffset(CONSUMER_NAME, lastReadId);
            total += rows.size();
            if (rows.size() < batchSize) {
                break;
            }
        }
        if (total > 0) {
            log.info("[Track] 用户反馈埋点入库完成 count={} offset={}", total, lastReadId);
        }
        return total;
    }

    /** 单条埋点解析后写入反馈表；评分非法直接丢弃，不阻塞位点推进。 */
    private void writeBack(TrackEvent row) {
        JsonNode props = readJson(row.getEntryDetail());
        RatingLevel level = RatingLevel.of(intOrNull(props, "rating"));
        if (level == null) {
            log.warn("[Track] 反馈埋点评分非法，跳过 messageId={}", row.getMessageId());
            return;
        }

        Feedback entity = new Feedback();
        entity.setRating(level.getScore());
        entity.setRatingLabel(level.getLabel());
        entity.setContent(truncate(text(props, "content"), MAX_CONTENT));
        entity.setIssueTypes(parseIssueTypes(props));
        entity.setContact(truncate(text(props, "contact"), MAX_CONTACT));
        entity.setClientVersion(truncate(text(props, "clientVersion"), MAX_CLIENT_VERSION));
        entity.setSource(FeedbackSource.CLIENT.name());
        entity.setEnvInfo(truncate(text(props, "envInfo"), MAX_ENV_INFO));
        entity.setIp(row.getClientIp());
        entity.setStatus(FeedbackStatus.PENDING.name());
        // 幂等键复用埋点 messageId，命中 uk_fingerprint 时 INSERT IGNORE 静默跳过。
        // messageId 为空时兜底随机 UUID（与 WEB 提交链路 FeedbackService.resolveFingerprint 对齐），
        // 避免空串被 uk_fingerprint 重复键静默吞掉后续反馈、或 null 时失去去重能力。
        String messageId = row.getMessageId();
        entity.setFingerprint(messageId != null && !messageId.isBlank() ? messageId : UUID.randomUUID().toString());
        entity.setUserId(row.getUserId());
        entity.setUserName(row.getUserName());
        entity.setDepartment(truncate(text(props, "department"), MAX_DEPARTMENT));
        entity.setTenantId(row.getTenantId());
        entity.setCreateBy(OPERATOR);
        entity.setUpdateBy(OPERATOR);

        feedbackMapper.insertFeedbackIgnore(entity);
    }

    /** 解析问题类型：支持 JSON 数组与逗号分隔字符串，非法 code 忽略。 */
    private String parseIssueTypes(JsonNode props) {
        if (props == null) {
            return null;
        }
        JsonNode node = props.get("issueTypes");
        if (node == null || node.isNull()) {
            return null;
        }
        List<String> raw = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(item -> raw.add(item.asText()));
        } else {
            for (String item : node.asText().split(",")) {
                raw.add(item);
            }
        }
        List<String> valid = raw.stream()
                .map(FeedbackIssueType::fromCode)
                .filter(java.util.Objects::nonNull)
                .map(Enum::name)
                .distinct()
                .toList();
        return valid.isEmpty() ? null : String.join(",", valid);
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private JsonNode readJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            log.warn("[Track] properties 解析失败，跳过该维度: {}", e.getMessage());
            return null;
        }
    }

    private String text(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asText().trim();
    }

    private Integer intOrNull(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asInt();
    }
}
