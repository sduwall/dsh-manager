package com.dsh.manager.service.cache;

import com.dsh.manager.domain.vo.ReleaseNoteVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 最新版本缓存 NoOp 实现（{@code redis.enabled=false}）：全部降级 DB 直查。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoOpReleaseLatestCache implements ReleaseLatestCache {

    @Override
    public ReleaseNoteVO get() {
        return null;
    }

    @Override
    public void put(ReleaseNoteVO latest) {
        // 旁路缓存
    }

    @Override
    public void evict() {
        // 旁路缓存
    }
}
