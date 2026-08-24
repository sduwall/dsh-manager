package com.dsh.manager.common;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 在线时长计算工具（无状态）。
 *
 * <p>在线时长 = 端点时间 − loginTime，单位秒：
 * <ul>
 *   <li>LOGIN/HEARTBEAT：端点时间取本次上报的 reportTime</li>
 *   <li>CLOSE：端点时间取 closeTime</li>
 *   <li>TIMEOUT：端点时间取末次心跳时间 last_heartbeat_time</li>
 * </ul>
 * 客户端时钟回拨导致端点时间早于 loginTime 时返回 0，保证非负。
 */
public final class OnlineDurationCalculator {

    private OnlineDurationCalculator() {
    }

    /**
     * 计算在线时长（秒）。
     *
     * @param loginTime 会话登录时间
     * @param endTime   端点时间（上报时间 / 关闭时间 / 末次心跳时间）
     * @return 非负秒数；任一入参为空或端点时间早于登录时间返回 0
     */
    public static long seconds(LocalDateTime loginTime, LocalDateTime endTime) {
        if (loginTime == null || endTime == null) {
            return 0L;
        }
        return Math.max(Duration.between(loginTime, endTime).getSeconds(), 0L);
    }
}
