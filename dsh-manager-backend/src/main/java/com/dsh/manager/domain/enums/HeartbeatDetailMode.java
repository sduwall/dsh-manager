package com.dsh.manager.domain.enums;

/**
 * 心跳明细存储模式。
 *
 * <p>FULL：全量保留心跳明细；SAMPLED：按采样率保留部分心跳明细。
 * LOGIN/CLOSE/TIMEOUT 不受采样影响，始终落明细。
 */
public enum HeartbeatDetailMode {
    /** 全量保留 */
    FULL,
    /** 采样保留 */
    SAMPLED
}
