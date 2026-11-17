package com.dsh.manager.domain.enums;

/**
 * 上报类型。客户端会话生命周期三段式上报。
 *
 * <p>LOGIN：登录；HEARTBEAT：心跳；CLOSE：关闭。
 * TIMEOUT / SUPERSEDED 均为服务端生成的事件（不在客户端上报，仅落明细日志）：
 * TIMEOUT 来自心跳超时兜底，SUPERSEDED 来自重启后新 LOGIN 对旧会话的接续收敛。
 */
public enum ReportType {
    /** 登录上报 */
    LOGIN,
    /** 心跳上报 */
    HEARTBEAT,
    /** 关闭上报 */
    CLOSE,
    /** 超时离线（服务端心跳超时兜底生成，仅明细日志） */
    TIMEOUT,
    /** 被新会话接续（服务端重复登录收敛生成，仅明细日志） */
    SUPERSEDED
}
