package com.dsh.manager.service.track;

import com.dsh.manager.common.CapabilityIdentity;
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
 * <p>事件名（entry_key）细分 10 类，本消费者统一处理（user_feedback 由 FeedbackTrackConsumer 处理）：
 * <ul>
 *   <li>plugin_market_install / plugin_market_uninstall / plugin_market_invoke</li>
 *   <li>skillhub_skill_install / skillhub_skill_uninstall / skillhub_skill_invoke</li>
 *   <li>local_plugin_upload / local_skill_upload（仅注册能力目录，不写日志）</li>
 *   <li>plugin_install_detail / skill_install_detail（富化安装事件，详情留 entry_detail）</li>
 * </ul>
 *
 * <p>capKind 完全由 entry_key 前缀推断（含 _skill_ → SKILL，其余 → PLUGIN），不读客户端参数。
 * 消费方式：按 {@code tbl_track_events.id} 递增，每批 {@code consume-batch-size}
 * 行，位点存 {@code tbl_track_consumer_offset}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CapabilityTrackConsumer {

    /** 位点名，与 tbl_track_consumer_offset.consumer_name 对应 */
    public static final String CONSUMER_NAME = "capability_dashboard";

    /** 能力相关埋点事件名（共 11 个；user_feedback 由 FeedbackTrackConsumer 处理） */
    private static final List<String> EVENTS = List.of(
            "plugin_market_install", "plugin_market_uninstall", "plugin_market_invoke",
            "skillhub_skill_install", "skillhub_skill_uninstall", "skillhub_skill_invoke",
            "local_plugin_upload", "local_skill_upload",
            "plugin_install_detail", "skill_install_detail",
            "client_app_download");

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

    /** 单条埋点解析后写回原有日志表：先按 entry_key 分流；capKind 完全由事件名推断。 */
    private void writeBack(TrackEvent row) {
        String entryKey = row.getEntryKey();
        JsonNode props = readJson(row.getEntryDetail());

        // 纯埋点：仅留 tbl_track_events 审计，不写业务表（避免污染看板指标）
        // —— 安装详情（capNames 全量清单）、客户端下载量（version）均属此类
        if (entryKey.endsWith("_install_detail") || "client_app_download".equals(entryKey)) {
            return;
        }

        // capKind 完全由事件名推断：含 _skill_ → SKILL，其余 → PLUGIN（不读客户端参数）
        String capKind = kindOf(entryKey);
        String capName = text(props, "capName");
        String capVersion = text(props, "capVersion");
        String eventTime = format(row.getEventTime());

        // 本地上传：注册能力目录（含 cap_desc），不写 install_log；capCode 缺省用 capName 兜底
        if (entryKey.endsWith("_upload")) {
            String capCode = CapabilityIdentity.resolveCode(text(props, "capCode"), capName);
            if (capCode == null) {
                // 编码与名称都为空，无法归类
                log.warn("[Track] 能力上传缺少 capCode/capName，无法归类跳过: entryKey={}, messageId={}",
                        entryKey, row.getMessageId());
                return;
            }
            String capDesc = text(props, "capDesc");
            capabilityMapper.upsertCapabilityInfoWithDesc(capCode, capName, capKind, capVersion, capDesc);
            return;
        }

        // 市场安装 / 卸载 / 调用：capCode 允许为空，缺省时按归类规则用 capName 兜底
        // （事件名只区分 plugin/skill，具体能力由 capCode/capName 归类得出）
        String capCode = CapabilityIdentity.resolveCode(text(props, "capCode"), capName);
        if (capCode == null) {
            log.warn("[Track] 能力事件缺少 capCode/capName，无法归类跳过: entryKey={}, messageId={}",
                    entryKey, row.getMessageId());
            return;
        }

        // 所有真正触发"安装/卸载/调用"的事件，先注册能力目录（无 cap_desc）
        capabilityMapper.upsertCapabilityInfo(capCode, capName, capKind, capVersion);

        // dsh 环境（Profile 名）由埋点 properties.profile 携带；旧埋点没有该字段时按
        // 空串「未指定」单独成组，不与带环境的快照互相覆盖。
        String profile = nullToEmpty(text(props, "profile"));

        if (entryKey.endsWith("_invoke")) {
            CapabilityInvokeUpload d = new CapabilityInvokeUpload();
            applyCommon(d, row, capCode, capName, capKind, capVersion);
            d.setProfile(profile);
            d.setInvokeStatus(intVal(props, "invokeStatus", 1));
            d.setDurationMs(intOrNull(props, "durationMs"));
            d.setResponseCode(text(props, "responseCode"));
            d.setInvokeTime(eventTime);
            capabilityMapper.insertInvokeLog(d);
            // 同步维护「当前调用」快照：调用即置 called=1
            capabilityMapper.upsertClientUsageValue(capCode, capKind, row.getClientId(), capVersion,
                    row.getTenantId(), row.getUserId(), row.getUserName(), row.getClientIp(),
                    profile, "called", 1);
            return;
        }

        // 其余：安装 / 卸载 → 安装日志
        boolean uninstall = entryKey.endsWith("_uninstall");
        int insOp = uninstall ? 0 : 1;
        int installStatus = intVal(props, "installStatus", 1);
        CapabilityInstallUpload d = new CapabilityInstallUpload();
        applyCommon(d, row, capCode, capName, capKind, capVersion);
        d.setProfile(profile);
        d.setInstallAction(insOp);
        d.setInstallStatus(installStatus);
        d.setInstallTime(eventTime);
        if (uninstall) {
            d.setUninstallTime(eventTime);
        }
        capabilityMapper.insertInstallLog(d);
        // 同步维护「当前在用」快照：成功安装=置 1，卸载或安装失败=置 0
        int used = (!uninstall && installStatus == 1) ? 1 : 0;
        capabilityMapper.upsertClientUsageValue(capCode, capKind, row.getClientId(), capVersion,
                row.getTenantId(), row.getUserId(), row.getUserName(), row.getClientIp(),
                profile, "used", used);
    }

    /** 公共字段填充（安装/调用共用）。 */
    private void applyCommon(CapabilityInstallUpload d, TrackEvent row, String capCode, String capName,
                             String capKind, String capVersion) {
        d.setMessageId(row.getMessageId());
        d.setCapCode(capCode);
        d.setCapName(capName);
        d.setCapKind(capKind);
        d.setCapVersion(capVersion);
        d.setTenantId(nullToEmpty(row.getTenantId()));
        d.setUserId(row.getUserId());
        d.setUserName(row.getUserName());
        d.setClientId(row.getClientId());
        d.setClientIp(row.getClientIp());
    }

    private void applyCommon(CapabilityInvokeUpload d, TrackEvent row, String capCode, String capName,
                             String capKind, String capVersion) {
        d.setMessageId(row.getMessageId());
        d.setCapCode(capCode);
        d.setCapName(capName);
        d.setCapKind(capKind);
        d.setCapVersion(capVersion);
        d.setTenantId(nullToEmpty(row.getTenantId()));
        d.setUserId(row.getUserId());
        d.setUserName(row.getUserName());
        d.setClientId(row.getClientId());
        d.setClientIp(row.getClientIp());
    }

    /** 由 entry_key 推断 capKind：含 _skill_ 视为 SKILL，其余 PLUGIN。 */
    private String kindOf(String entryKey) {
        return entryKey != null && entryKey.contains("_skill_") ? KIND_SKILL : KIND_PLUGIN;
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
            log.warn("[Track] entry_detail 解析失败，跳过该维度: {}", e.getMessage());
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
