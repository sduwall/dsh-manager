package com.dsh.manager.service.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 无 Redis 时的空实现（redis.enabled=false 或未配置）。
 *
 * <p>此时集群一致性完全由 DB 版本探测 + 全量校对保证，功能不缺失，只是广播唤醒消失。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpGeneralSettingSupport implements GeneralSettingRedisSupport {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public void publishVersion(long version) {
        // 无 Redis：各节点靠 versionProbeInterval 自行发现变更
    }

    @Override
    public String readSnapshot(long expectedVersion) {
        return null;
    }

    @Override
    public void writeSnapshot(long version, String valuesJson) {
        // 无 Redis：DB 仍是唯一权威源
    }
}
