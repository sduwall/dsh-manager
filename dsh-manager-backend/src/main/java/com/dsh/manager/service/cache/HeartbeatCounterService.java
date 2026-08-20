package com.dsh.manager.service.cache;

import java.time.LocalDateTime;

/**
 * 心跳序号计数器（服务端采样判定依据）。
 *
 * <p>Redis 启用：{@code INCR hb:{clientId}:{loginTime}} 返回单调递增的心跳序号，
 * 采样判定 {@code seq % denominator < numerator}，比例精确且防客户端作弊。
 * Redis 关闭/故障：NoOp 返回 -1，调用方回退会话哈希近似采样。
 */
public interface HeartbeatCounterService {

    /** 递增并返回该会话心跳序号（1 起）；-1 表示计数不可用（回退哈希采样）。 */
    long increment(String clientId, LocalDateTime loginTime);
}
