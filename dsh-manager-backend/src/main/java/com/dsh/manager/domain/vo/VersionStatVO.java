package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 版本分布统计 VO。
 *
 * <p>统计单元为<b>设备</b>而非会话行：一台设备一天重启多次只记一次，
 * 以其在时间窗口内<b>最后一次登录</b>的版本归属。这样版本占比反映装机分布，
 * 不会被重度重启用户扭曲。会话次数单独作为流量辅助指标，不与装机口径混算。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class VersionStatVO {

    private String clientVersion;

    /** 活跃设备数：窗口内最后一次登录落在该版本的去重设备数（主指标）。 */
    private long deviceCount;

    /** 在线设备数：上述设备中当前状态为 ONLINE 的去重设备数（存量截面）。 */
    private long onlineCount;

    /** 会话次数：窗口内该版本上报的会话行数（流量辅助指标，不去重）。 */
    private long sessionCount;

    /** 装机占比 = deviceCount / 全部活跃设备数，0~1（保留 3 位小数）。 */
    private double ratio;

    /** 是否为最新版本（按 semver 与最新发布说明版本比较）。 */
    private boolean latest;
}
