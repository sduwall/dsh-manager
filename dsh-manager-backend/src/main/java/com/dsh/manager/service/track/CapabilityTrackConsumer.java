package com.dsh.manager.service.track;

import com.dsh.manager.config.TrackProperties;
import com.dsh.manager.domain.entity.TrackEvent;
import com.dsh.manager.repository.CapabilityTrackMapper;
import com.dsh.manager.repository.TrackConsumerOffsetMapper;
import com.dsh.manager.repository.TrackEventMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 技能/插件业务消费任务：增量消费原始埋点明细，聚合后写入业务展示表。
 *
 * <p>消费方式：按 {@code tbl_track_events.id} 递增，每批 {@code consume-batch-size}（默认 20）行，
 * 位点存 {@code tbl_track_consumer_offset}，断点续消费；单批聚合完立即写库并推进位点，
 * 常驻内存只有一批数据，与埋点总量无关，适配小内存服务。
 *
 * <p>聚合维度取自 {@code properties} 内的自定义字段（capCode/capKind/...），
 * 新增维度只需改本任务，上报链路无需改动；新增业务只需再加一个消费任务 + 一张展示表。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CapabilityTrackConsumer {

    /** 位点名，与 tbl_track_consumer_offset.consumer_name 对应 */
    public static final String CONSUMER_NAME = "capability_dashboard";

    /** 安装/卸载事件名 */
    private static final String EVENT_INSTALL = "capability_install";
    /** 调用事件名 */
    private static final String EVENT_INVOKE = "capability_invoke";
    private static final List<String> EVENTS = List.of(EVENT_INSTALL, EVENT_INVOKE);

    private static final String KIND_SKILL = "SKILL";
    private static final String KIND_PLUGIN = "PLUGIN";

    private final TrackEventMapper trackEventMapper;
    private final TrackConsumerOffsetMapper offsetMapper;
    private final CapabilityTrackMapper dashboardMapper;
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
            aggregateAndWrite(rows);
            lastReadId = rows.get(rows.size() - 1).getId();
            offsetMapper.upsertOffset(CONSUMER_NAME, lastReadId);
            total += rows.size();
            if (rows.size() < batchSize) {
                break;
            }
        }
        if (total > 0) {
            log.info("[Track] 技能/插件聚合完成 count={} offset={}", total, lastReadId);
        }
        return total;
    }

    /** 单批内先按维度合并，减少 upsert 次数；批大小恒定，内存占用恒定。 */
    private void aggregateAndWrite(List<TrackEvent> rows) {
        Map<DailyKey, DailyMetric> dailyMap = new LinkedHashMap<>();
        Map<UserKey, Long> userMap = new LinkedHashMap<>();

        for (TrackEvent row : rows) {
            JsonNode props = readJson(row.getProperties());
            String capCode = text(props, "capCode");
            if (capCode == null || capCode.isEmpty()) {
                continue;
            }
            String capKind = KIND_SKILL.equalsIgnoreCase(text(props, "capKind")) ? KIND_SKILL : KIND_PLUGIN;
            String tenantId = row.getTenantId() == null ? "" : row.getTenantId();
            LocalDate statDate = row.getEventTime().toLocalDate();

            DailyKey key = new DailyKey(statDate, capKind, capCode, tenantId);
            DailyMetric metric = dailyMap.computeIfAbsent(key, k -> new DailyMetric());
            metric.capName = firstNonEmpty(text(props, "capName"), metric.capName);
            metric.tenantName = firstNonEmpty(row.getTenantName(), metric.tenantName);

            if (EVENT_INSTALL.equals(row.getEvent())) {
                // installAction: 1-安装 0-卸载；缺省按安装
                boolean uninstall = intVal(props, "installAction", 1) == 0;
                if (uninstall) {
                    metric.uninstallCount++;
                } else {
                    metric.installCount++;
                    if (intVal(props, "installStatus", 1) == 1) {
                        metric.installSuccess++;
                    }
                }
            } else if (EVENT_INVOKE.equals(row.getEvent())) {
                metric.invokeCount++;
                metric.durationSumMs += Math.max(intVal(props, "durationMs", 0), 0);
                if (intVal(props, "invokeStatus", 1) == 1) {
                    metric.invokeSuccess++;
                    // 去重用户口径与既有看板一致：user_id 非空取 user_id，否则取 client_id
                    String userKey = firstNonEmpty(row.getUserId(), row.getClientId());
                    if (userKey != null) {
                        userMap.merge(new UserKey(statDate, capKind, capCode, tenantId, userKey), 1L, Long::sum);
                    }
                }
            }
        }

        dailyMap.forEach((k, m) -> dashboardMapper.upsertDaily(k.statDate, k.capKind, k.capCode, m.capName,
                k.tenantId, m.tenantName, m.installCount, m.installSuccess, m.uninstallCount,
                m.invokeCount, m.invokeSuccess, m.durationSumMs));
        userMap.forEach((k, c) -> dashboardMapper.upsertUser(k.statDate, k.capKind, k.capCode, k.tenantId,
                k.userKey, c));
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

    private int intVal(JsonNode node, String field, int def) {
        if (node == null) {
            return def;
        }
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? def : v.asInt(def);
    }

    private String firstNonEmpty(String a, String b) {
        return a != null && !a.isEmpty() ? a : b;
    }

    /** 日聚合维度键 */
    private record DailyKey(LocalDate statDate, String capKind, String capCode, String tenantId) {}

    /** 去重用户维度键 */
    private record UserKey(LocalDate statDate, String capKind, String capCode, String tenantId, String userKey) {}

    /** 单批内的累加指标（可变，仅方法内使用） */
    private static final class DailyMetric {
        private String capName;
        private String tenantName;
        private long installCount;
        private long installSuccess;
        private long uninstallCount;
        private long invokeCount;
        private long invokeSuccess;
        private long durationSumMs;
    }
}
