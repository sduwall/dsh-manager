package com.dsh.manager.service.track;

import com.dsh.manager.common.IpUtils;
import com.dsh.manager.common.LenientLocalDateTimeParser;
import com.dsh.manager.config.TrackProperties;
import com.dsh.manager.domain.dto.TrackBatchRequest;
import com.dsh.manager.domain.dto.TrackEventDTO;
import com.dsh.manager.domain.entity.TrackEvent;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.TrackEventMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 埋点上报服务：接收 Segment 协议 batch，直接批量写入原始明细表。
 *
 * <p>链路上无内存队列、无 MQ，瞬时尖峰由网关/接口限流兜底；
 * 写入使用 {@code INSERT IGNORE}，靠 {@code uk_msg_id(message_id)} 实现幂等，
 * 客户端重试同一 messageId 不会产生重复明细。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrackService {

    /** Segment 默认事件类型 */
    private static final String DEFAULT_TYPE = "track";
    private static final int MAX_TYPE_LEN = 32;
    private static final int MAX_NAME_LEN = 128;
    private static final int MAX_ID_LEN = 64;

    private final TrackEventMapper trackEventMapper;
    private final TrackProperties trackProperties;

    /**
     * 批量落库原始埋点明细。
     *
     * @param request batch 请求体
     * @param httpRequest 当前请求（用于 clientIp 兜底解析）
     * @return 实际写入行数（重复 messageId 被忽略后不计入）
     */
    public int report(TrackBatchRequest request, HttpServletRequest httpRequest) {
        List<TrackEventDTO> batch = request.getBatch();
        int max = trackProperties.getMaxBatchSize();
        if (batch.size() > max) {
            throw new ParamValidateException("单次上报最多 " + max + " 条，当前 " + batch.size() + " 条");
        }
        String fallbackIp = IpUtils.resolveClientIp(httpRequest);
        List<TrackEvent> entities = new ArrayList<>(batch.size());
        for (TrackEventDTO dto : batch) {
            entities.add(toEntity(dto, fallbackIp));
        }
        int rows = trackEventMapper.batchInsertIgnore(entities);
        log.debug("[Track] 上报 batch={} 实际入库={}", entities.size(), rows);
        return rows;
    }

    /**
     * 清理过期原始明细：只保留 {@code retention-days}（默认 90）天。
     *
     * <p>按 {@code create_time} 走 idx_create_time，分批 DELETE（每批 {@code clean-batch-size}），
     * 避免长事务与大事务锁表；单次调度最多删除 {@code consume-max-loops} 批，剩余留给下次。
     *
     * @return 本次删除行数
     */
    public int cleanExpired() {
        LocalDateTime threshold = LocalDateTime.now().minusDays(trackProperties.getRetentionDays());
        int size = trackProperties.getCleanBatchSize();
        int total = 0;
        for (int i = 0; i < trackProperties.getConsumeMaxLoops(); i++) {
            int deleted = trackEventMapper.deleteBefore(threshold, size);
            total += deleted;
            if (deleted < size) {
                break;
            }
        }
        if (total > 0) {
            log.info("[Track] 清理过期埋点明细 count={} before={}", total, threshold);
        }
        return total;
    }

    private TrackEvent toEntity(TrackEventDTO dto, String fallbackIp) {
        String clientIp = trim(dto.getClientIp());
        if (clientIp == null || clientIp.isEmpty()) {
            clientIp = fallbackIp;
        }
        if (clientIp == null || clientIp.isEmpty()) {
            throw new ParamValidateException("clientIp 不能为空");
        }
        // messageId 已移出顶层，必须位于 entry_detail 内（幂等键）；客户端未传时后端补 UUID v4
        JsonNode entryDetail = dto.getEntryDetail();
        if (entryDetail == null || entryDetail.isNull() || !entryDetail.isObject()) {
            throw new ParamValidateException("entry_detail 必须为 JSON 对象");
        }
        String messageId = textOf(entryDetail.get("messageId"));
        boolean generated = false;
        if (messageId == null || messageId.isEmpty()) {
            messageId = "MSG-" + UUID.randomUUID().toString();
            ((ObjectNode) entryDetail).put("messageId", messageId);
            generated = true;
        }
        if (generated) {
            log.debug("[Track] entry_detail.messageId 缺省，后端补 UUID={}", messageId);
        }

        TrackEvent e = new TrackEvent();
        e.setMessageId(cut(messageId, MAX_ID_LEN));
        e.setType(cut(defaultIfBlank(dto.getType(), DEFAULT_TYPE), MAX_TYPE_LEN));
        e.setEntryKey(cut(dto.getEntryKey(), MAX_NAME_LEN));
        e.setAppId(cut(dto.getAppId(), MAX_NAME_LEN));
        e.setUserId(cut(dto.getUserId(), MAX_ID_LEN));
        e.setUserName(cut(dto.getUserName(), MAX_NAME_LEN));
        e.setTenantId(cut(defaultIfBlank(dto.getTenantId(), ""), MAX_ID_LEN));
        e.setTenantName(cut(dto.getTenantName(), MAX_NAME_LEN));
        e.setClientId(cut(dto.getClientId(), MAX_NAME_LEN));
        e.setClientIp(cut(clientIp, IpUtils.MAX_IP_LENGTH));
        e.setAnonymousId(cut(dto.getAnonymousId(), MAX_ID_LEN));
        e.setEventTime(parseTime(dto.getTimestamp()));
        e.setContext(toJsonText(dto.getContext()));
        e.setEntryDetail(toJsonText(dto.getEntryDetail()));
        return e;
    }

    /** 取 JSON 文本字段并去空格；null/空返回 null。 */
    private String textOf(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String s = node.asText();
        return s == null ? null : s.trim();
    }

    /** 事件时间：解析失败或缺省时取服务端当前时间，避免整批因单条脏时间失败。 */
    private LocalDateTime parseTime(String timestamp) {
        try {
            LocalDateTime t = LenientLocalDateTimeParser.parse(timestamp);
            return t != null ? t : LocalDateTime.now();
        } catch (Exception ex) {
            return LocalDateTime.now();
        }
    }

    private String toJsonText(JsonNode node) {
        return node == null || node.isNull() ? null : node.toString();
    }

    private String defaultIfBlank(String v, String def) {
        return v == null || v.isBlank() ? def : v.trim();
    }

    private String trim(String v) {
        return v == null ? null : v.trim();
    }

    private String cut(String v, int max) {
        if (v == null) {
            return null;
        }
        String s = v.trim();
        return s.length() > max ? s.substring(0, max) : s;
    }
}
