package com.dsh.manager.domain.enums;

/**
 * 上报类型。客户端会话生命周期三段式上报。
 *
 * <p>LOGIN：登录；HEARTBEAT：心跳；CLOSE：关闭。
 * TIMEOUT 为服务端超时检测生成的兜底事件（不在客户端上报，仅落明细日志）。
 */
public enum ReportType {
    /** 登录上报 */
    LOGIN,
    /** 心跳上报 */
    HEARTBEAT,
    /** 关闭上报 */
    CLOSE,
    /** 超时离线（服务端生成，仅明细日志） */
    TIMEOUT
}
