package com.dsh.manager.service.track;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dsh.manager.config.TrackProperties;
import com.dsh.manager.domain.dto.TrackConfigSaveRequest;
import com.dsh.manager.domain.entity.TrackConfig;
import com.dsh.manager.domain.vo.TrackConfigResultVO;
import com.dsh.manager.domain.vo.TrackConfigVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.TrackConfigMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 埋点配置服务：后台可视化维护 + SDK 低频拉取。
 *
 * <p>拉取侧带进程内缓存（TTL 见 {@code dsh.track.config-cache-ttl}），配置变更后立即失效；
 * 缓存条目仅为若干事件配置，占用恒定且极小，适配小内存服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrackConfigService {

    private final TrackConfigMapper mapper;
    private final TrackProperties trackProperties;
    private final ObjectMapper objectMapper;

    /** appId -> 缓存条目；配置为低频变更的小数据集，全量缓存无内存压力 */
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    // ===================== SDK 拉取 =====================

    /** 按 appId 拉取事件配置（命中本地缓存则不查库）。 */
    public TrackConfigResultVO loadConfig(String appId) {
        if (appId == null || appId.isBlank()) {
            throw new ParamValidateException("appId 不能为空");
        }
        String key = appId.trim();
        long now = System.currentTimeMillis();
        CacheEntry entry = cache.get(key);
        if (entry != null && entry.expireAt > now) {
            return entry.value;
        }
        TrackConfigResultVO result = queryConfig(key);
        cache.put(key, new CacheEntry(result, now + trackProperties.getConfigCacheTtl().toMillis()));
        return result;
    }

    private TrackConfigResultVO queryConfig(String appId) {
        List<TrackConfig> rows = mapper.selectList(new LambdaQueryWrapper<TrackConfig>()
                .eq(TrackConfig::getAppId, appId)
                .orderByAsc(TrackConfig::getId));
        List<TrackConfigVO> events = new ArrayList<>(rows.size());
        long version = 0L;
        for (TrackConfig row : rows) {
            TrackConfigVO vo = new TrackConfigVO();
            vo.setEvent(row.getEvent());
            vo.setEventDesc(row.getEventDesc());
            vo.setEnabled(row.getEnabled() != null && row.getEnabled() == 1);
            vo.setSampleRate(row.getSampleRate());
            vo.setAllowDimensions(parseDimensions(row.getAllowDimensions()));
            events.add(vo);
            if (row.getUpdateTime() != null) {
                long ts = row.getUpdateTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                version = Math.max(version, ts);
            }
        }
        TrackConfigResultVO result = new TrackConfigResultVO();
        result.setAppId(appId);
        result.setVersion(version);
        result.setEvents(events);
        return result;
    }

    // ===================== 后台维护 =====================

    /** 全部配置（供管理端表格展示，可按 appId 过滤）。 */
    public List<TrackConfig> listAll(String appId) {
        LambdaQueryWrapper<TrackConfig> wrapper = new LambdaQueryWrapper<TrackConfig>()
                .orderByDesc(TrackConfig::getId);
        if (appId != null && !appId.isBlank()) {
            wrapper.eq(TrackConfig::getAppId, appId.trim());
        }
        return mapper.selectList(wrapper);
    }

    /** 新增配置。 */
    public TrackConfig create(TrackConfigSaveRequest req) {
        TrackConfig entity = toEntity(req, null);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该应用下事件已存在");
        }
        evict(entity.getAppId());
        return entity;
    }

    /** 编辑配置。 */
    public TrackConfig update(Long id, TrackConfigSaveRequest req) {
        TrackConfig existing = mapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配置不存在");
        }
        TrackConfig entity = toEntity(req, id);
        try {
            mapper.updateById(entity);
        } catch (DuplicateKeyException e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该应用下事件已存在");
        }
        evict(existing.getAppId());
        evict(entity.getAppId());
        return entity;
    }

    /** 删除配置。 */
    public void delete(Long id) {
        TrackConfig existing = mapper.selectById(id);
        if (existing == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配置不存在");
        }
        mapper.deleteById(id);
        evict(existing.getAppId());
    }

    /** 清空全部拉取缓存（管理端手动刷新）。 */
    public void refresh() {
        cache.clear();
        log.info("[Track] 埋点配置缓存已清空");
    }

    private void evict(String appId) {
        if (appId != null) {
            cache.remove(appId.trim());
        }
    }

    private TrackConfig toEntity(TrackConfigSaveRequest req, Long id) {
        TrackConfig entity = new TrackConfig();
        entity.setId(id);
        entity.setAppId(req.getAppId().trim());
        entity.setEvent(req.getEvent().trim());
        entity.setEventDesc(req.getEventDesc());
        entity.setEnabled(req.getEnabled() == null || req.getEnabled() ? 1 : 0);
        entity.setSampleRate(req.getSampleRate());
        entity.setAllowDimensions(writeDimensions(req.getAllowDimensions()));
        entity.setRemark(req.getRemark());
        return entity;
    }

    private List<String> parseDimensions(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.warn("[Track] allow_dimensions 解析失败，按不限制处理: {}", json);
            return Collections.emptyList();
        }
    }

    private String writeDimensions(List<String> dimensions) {
        if (dimensions == null || dimensions.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(dimensions);
        } catch (Exception e) {
            throw new ParamValidateException("允许维度格式非法");
        }
    }

    /** 拉取缓存条目（不可变，读多写少）。 */
    private record CacheEntry(TrackConfigResultVO value, long expireAt) {}
}
