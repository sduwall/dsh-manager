package com.dsh.manager.domain.enums;

/**
 * 会话状态。
 *
 * <p>ONLINE：在线；CLOSED：正常关闭；TIMEOUT：超时离线/异常退出（服务端兜底判定）；
 * SUPERSEDED：被同客户端的新会话接续（重启 App 后新 LOGIN 收敛旧会话，非异常）。
 */
public enum SessionStatus {
    /** 在线 */
    ONLINE,
    /** 正常关闭 */
    CLOSED,
    /** 超时离线/异常退出（心跳超时兜底判定） */
    TIMEOUT,
    /** 被新会话接续：重启进程后新 LOGIN 收敛旧 ONLINE 会话，与异常超时区分 */
    SUPERSEDED
}
