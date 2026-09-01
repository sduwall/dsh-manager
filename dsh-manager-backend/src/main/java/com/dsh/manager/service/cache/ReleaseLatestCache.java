package com.dsh.manager.service.cache;

import com.dsh.manager.domain.vo.ReleaseNoteVO;

/**
 * 【版本情况】最新版本缓存（读加速，可选）。
 *
 * <p>版本内容读多写少，最新版本为全站高频读取点（前端红点检测），故单独缓存。
 * 缓存仅为加速，DB 为唯一真实数据源：Redis 关闭或故障时降级 DB 直查，功能不受影响。
 *
 * <p>一致性策略：发布/下线/删除时**主动删除**缓存（而非更新），避免集群多实例
 * 并发写导致旧值回写；TTL 作为最终一致兜底。
 */
public interface ReleaseLatestCache {

    /** 读取最新版本缓存；未命中返回 null。 */
    ReleaseNoteVO get();

    /** 写入最新版本缓存（带 TTL）。 */
    void put(ReleaseNoteVO latest);

    /** 失效最新版本缓存。 */
    void evict();
}
