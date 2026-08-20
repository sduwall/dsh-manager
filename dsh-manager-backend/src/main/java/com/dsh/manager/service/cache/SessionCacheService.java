package com.dsh.manager.service.cache;

import com.dsh.manager.domain.entity.ClientSessionReport;

import java.time.LocalDateTime;

/**
 * 在线会话缓存服务。
 *
 * <p>Redis 启用时：{@code session:{clientId}:{loginTime}} → 会话摘要，TTL=session-cache-ttl；
 * Redis 关闭/故障：NoOp 空实现，回退 DB。
 *
 * <p>cache-aside 写穿：先写 DB 成功后更新 Redis；CLOSE/TIMEOUT 主动删除。
 */
public interface SessionCacheService {

    /** 写/更新会话缓存（LOGIN/HEARTBEAT 后调用）。 */
    void putSession(ClientSessionReport session);

    /** 读取会话缓存；未命中返回 null（回查 DB）。 */
    ClientSessionReport getSession(String clientId, LocalDateTime loginTime);

    /** 删除会话缓存（CLOSE/TIMEOUT 后调用）。 */
    void evictSession(String clientId, LocalDateTime loginTime);
}
