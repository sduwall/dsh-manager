package com.dsh.manager.service.track;

import com.dsh.manager.config.TrackProperties;
import com.dsh.manager.domain.dto.CapabilityInstallUpload;
import com.dsh.manager.domain.dto.CapabilityInvokeUpload;
import com.dsh.manager.domain.entity.TrackEvent;
import com.dsh.manager.repository.CapabilityMapper;
import com.dsh.manager.repository.TrackConsumerOffsetMapper;
import com.dsh.manager.repository.TrackEventMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 技能/插件业务消费任务：增量消费原始埋点明细，解析后写回技能/插件原有日志表。
 *
 * <p>不为埋点单独建展示表，解析结果直接落 {@code tbl_plugin_install_log} /
 * {@code tbl_plugin_invoke_log} /{@code tbl_skill_install_log} / {@code tbl_skill_invoke_log}，
 * 与既有上传接口写入的是同一批表，看板查询逻辑完全复用。
 *
 * <p>消费方式：按 {@code tbl_track_events.id} 递增，每批 {@code consume-batch-size}（默认 20）行，
 * 位点存 {@code tbl_track_consumer_offset}，断点续消费；单批处理完立即推进位点，
 * 常驻内存只有一批数据，与埋点总量无关，适配小内存服务。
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

    /** 日志表时间列的字符串格式，与 XML 内 STR_TO_DATE 的格式串一致 */
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TrackEventMapper trackEventMapper;
    private final TrackConsumerOffsetMapper offsetMapper;
    private final CapabilityMapper capabilityMapper;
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
            log.info("[Track] 技能/插件埋点入库完成 count={} offset={}", total, lastReadId);
        }
        return total;
    }

    /** 单条埋点解析后写回原有日志表：先注册目录，再插明细。 */
    private void writeBack(TrackEvent row) {
        JsonNode props = readJson(row.getProperties());
        String capCode = text(props, "capCode");
        if (capCode == null || capCode.isEmpty()) {
            return;
        }
        String capKind = KIND_SKILL.equalsIgnoreCase(text(props, "capKind")) ? KIND_SKILL : KIND_PLUGIN;
        String capName = text(props, "capName");
        String capVersion = text(props, "capVersion");
        String eventTime = format(row.getEventTime());

        capabilityMapper.upsertCapabilityInfo(capCode, capName, capKind, capVersion);

        if (EVENT_INSTALL.equals(row.getEvent())) {
            CapabilityInstallUpload d = new CapabilityInstallUpload();
            d.setMessageId(row.getMessageId());
            d.setCapCode(capCode);
            d.setCapName(capName);
            d.setCapKind(capKind);
            d.setCapVersion(capVersion);
            d.setTenant(nullToEmpty(row.getTenantId()));
            d.setUserId(row.getUserId());
            d.setUserName(row.getUserName());
            d.setClientId(row.getClientId());
            d.setClientIp(row.getClientIp());
            // installAction: 1-安装 0-卸载；缺省按安装
            int action = intVal(props, "installAction", 1);
            d.setInstallAction(action);
            d.setInstallStatus(intVal(props, "installStatus", 1));
            d.setInstallTime(eventTime);
            if (action == 0) {
                d.setUninstallTime(eventTime);
            }
            capabilityMapper.insertInstallLog(d);
            // 同步维护「当前在用」快照：安装=置 1，卸载=置 0（installAction 缺省按安装）
            capabilityMapper.upsertClientUsageValue(capCode, capKind, row.getClientId(), capVersion,
                    row.getTenantId(), row.getUserId(), row.getUserName(), row.getClientIp(),
                    "used", action == 0 ? 0 : 1);
        } else if (EVENT_INVOKE.equals(row.getEvent())) {
            CapabilityInvokeUpload d = new CapabilityInvokeUpload();
            d.setMessageId(row.getMessageId());
            d.setCapCode(capCode);
            d.setCapName(capName);
            d.setCapKind(capKind);
            d.setCapVersion(capVersion);
            d.setTenant(nullToEmpty(row.getTenantId()));
            d.setUserId(row.getUserId());
            d.setUserName(row.getUserName());
            d.setClientId(row.getClientId());
            d.setClientIp(row.getClientIp());
            d.setInvokeStatus(intVal(props, "invokeStatus", 1));
            d.setDurationMs(intOrNull(props, "durationMs"));
            d.setResponseCode(text(props, "responseCode"));
            d.setInvokeTime(eventTime);
            capabilityMapper.insertInvokeLog(d);
            // 同步维护「当前调用」快照：调用即置 called=1
            capabilityMapper.upsertClientUsageValue(capCode, capKind, row.getClientId(), capVersion,
                    row.getTenantId(), row.getUserId(), row.getUserName(), row.getClientIp(),
                    "called", 1);
        }
    }

    private String format(LocalDateTime time) {
        return time == null ? null : time.format(TIME_FMT);
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s;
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
        Integer v = intOrNull(node, field);
        return v == null ? def : v;
    }

    private Integer intOrNull(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asInt();
    }
}
