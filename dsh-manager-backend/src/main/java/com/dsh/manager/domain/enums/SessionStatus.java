package com.dsh.manager.domain.enums;

/**
 * 会话状态。
 *
 * <p>ONLINE：在线；CLOSED：正常关闭；TIMEOUT：超时离线/异常退出（服务端兜底判定）。
 */
public enum SessionStatus {
    /** 在线 */
    ONLINE,
    /** 正常关闭 */
    CLOSED,
    /** 超时离线/异常退出 */
    TIMEOUT
}
