package com.dsh.manager.service.plugin;

import com.dsh.manager.domain.entity.PluginSetting;
import com.dsh.manager.repository.PluginSettingMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 插件/技能分发设置：内存缓存 + DB 落库。读写低频（管理动作），性能无碍。
 *
 * <p>键：{@code plugin.source-base-url}（插件与技能共用的源 registry 基址，默认 npm registry）、
 * {@code plugin.storage-path}（插件与技能共用的本地存储根目录，默认 ./data/plugins，
 * 内部按 capType 分层）。未命中 DB 时回退到内置默认值。
 * 键名保留 {@code plugin.*} 前缀以兼容存量数据，不代表仅服务于插件。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginSettingService {

    public static final String KEY_SOURCE_BASE_URL = "plugin.source-base-url";
    public static final String KEY_STORAGE_PATH = "plugin.storage-path";
    public static final String DEFAULT_SOURCE_BASE_URL = "https://registry.npmjs.org";
    public static final String DEFAULT_STORAGE_PATH = "./data/plugins";

    private final PluginSettingMapper mapper;
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    @PostConstruct
    public void init() {
        refresh();
    }

    /** 全量重载内存缓存，并补齐默认值（使默认值始终可读，无需预先写库）。 */
    public void refresh() {
        cache.clear();
        List<PluginSetting> all = mapper.selectList(null);
        for (PluginSetting s : all) {
            cache.put(s.getSettingKey(), s.getSettingValue());
        }
        cache.putIfAbsent(KEY_SOURCE_BASE_URL, DEFAULT_SOURCE_BASE_URL);
        cache.putIfAbsent(KEY_STORAGE_PATH, DEFAULT_STORAGE_PATH);
    }

    public String getSourceBaseUrl() {
        return cache.getOrDefault(KEY_SOURCE_BASE_URL, DEFAULT_SOURCE_BASE_URL);
    }

    public String getStoragePath() {
        return cache.getOrDefault(KEY_STORAGE_PATH, DEFAULT_STORAGE_PATH);
    }

    /** 前端读取：返回驼峰字段。 */
    public Map<String, String> getSettings() {
        Map<String, String> m = new HashMap<>();
        m.put("sourceBaseUrl", getSourceBaseUrl());
        m.put("storagePath", getStoragePath());
        return m;
    }

    /** 写库 + 即时刷新缓存（upsert）。 */
    public void save(String key, String value, String remark) {
        PluginSetting existing = mapper.selectById(key);
        if (existing != null) {
            existing.setSettingValue(value);
            existing.setRemark(remark);
            mapper.updateById(existing);
        } else {
            PluginSetting s = new PluginSetting();
            s.setSettingKey(key);
            s.setSettingValue(value);
            s.setRemark(remark);
            mapper.insert(s);
        }
        refresh();
        log.info("[PluginSetting] 已保存 {} = {}", key, value);
    }
}
