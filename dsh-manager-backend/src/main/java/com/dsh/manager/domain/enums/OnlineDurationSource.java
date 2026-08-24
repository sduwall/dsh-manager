package com.dsh.manager.domain.enums;

/**
 * 在线时长来源。
 *
 * <p>SERVER：服务端按 {@code loginTime} 与端点时间计算，忽略客户端上报值（默认，防时钟漂移/伪造）；
 * CLIENT：沿用客户端上报的 {@code onlineDuration}（前向兼容旧客户端），未上报时回退服务端计算。
 */
public enum OnlineDurationSource {
    /** 服务端计算 */
    SERVER,
    /** 客户端上报 */
    CLIENT
}
