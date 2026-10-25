package com.dsh.manager.service.ratelimit;

import com.dsh.manager.domain.dto.RateLimitSettingSaveRequest;
import com.dsh.manager.domain.entity.GlobalRateLimitSetting;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.GlobalRateLimitSettingMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * 限流兜底设置管理：读内存快照、写库并即时广播集群刷新。
 *
 * <p>写后 {@link RateLimitSettingCache#refresh()} 重载本实例 + {@link RateLimitSettingCache#broadcastRefresh()}
 * 经 Redis 广播其他实例，使 fallback / node-count 变更无需重启即生效。Redis 关闭时其他实例
 * 由 15s 轮询自动对齐。该写操作属低频管理动作，不影响请求路径性能。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApiRateLimitSettingService {

    /** 单行配置固定主键。 */
    private static final long SETTING_ID = 1L;

    private final GlobalRateLimitSettingMapper mapper;
    private final RateLimitSettingCache settingCache;

    /** 当前设置：优先内存快照，缺失时回源 DB（避免返回 null）。 */
    public GlobalRateLimitSetting get() {
        GlobalRateLimitSetting s = settingCache.get();
        return s != null ? s : mapper.selectById(SETTING_ID);
    }

    /** 保存兜底设置（校验 + 落库 + 即时刷新集群缓存）。 */
    public GlobalRateLimitSetting save(RateLimitSettingSaveRequest req) {
        String fb = req.getFallback().trim().toUpperCase(Locale.ROOT);
        if (!"DB".equals(fb) && !"LOCAL".equals(fb)) {
            throw new ParamValidateException("兜底类型非法，应为 DB / LOCAL");
        }
        GlobalRateLimitSetting entity = new GlobalRateLimitSetting();
        entity.setId(SETTING_ID);
        entity.setFallback(fb);
        entity.setNodeCount(req.getNodeCount());
        mapper.updateById(entity);
        // 本实例立即重载 + 广播其他实例
        settingCache.refresh();
        settingCache.broadcastRefresh();
        log.info("[RateLimit] 兜底设置已保存并广播 fallback={}, nodeCount={}", fb, req.getNodeCount());
        return get();
    }
}
