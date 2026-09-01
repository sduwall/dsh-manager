package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 全局限流配置（{@code dsh.rate-limit.*}）。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "dsh.rate-limit")
public class RateLimitProperties {

    /** Redis 广播频道：管理端改规则后通知各实例即时重载。 */
    private String redisChannel = "dsh:ratelimit:refresh";

    /** Redis 广播频道：管理端改兜底设置(fallback/node-count)后通知各实例即时重载。 */
    private String settingChannel = "dsh:ratelimit:setting:refresh";

    /** 限流计数键前缀。 */
    private String keyPrefix = "dsh:ratelimit:";

    /**
     * Redis 不可用时的兜底计数器类型<b>初始默认值</b>（首次建表种子值）。
     *
     * <p>运行时真实值由 {@code tbl_api_rate_limit_setting} 单行驱动、可经前端实时修改落库，
     * 见 {@link com.dsh.manager.service.ratelimit.RateLimitSettingCache}：
     * <ul>
     *   <li>{@link Fallback#DB}：走数据库集中计数（集群一致，但每请求一次 DB）；</li>
     *   <li>{@link Fallback#LOCAL}：走进程内内存计数（零延迟、无外部依赖，但每节点独立，
     *       单机限额 = 总量 / nodeCount 以近似全局限额）。</li>
     * </ul>
     * 默认 {@link Fallback#DB}（与历史行为一致）。
     */
    private Fallback fallback = Fallback.DB;

    /**
     * 本地兜底（{@link Fallback#LOCAL}）时的集群机器个数<b>初始默认值</b>。
     * 用于把规则配置的总量分摊到单节点：单机限额 = ceil(总量 / nodeCount)。
     * 必须 &ge; 1；配置 &le; 0 时按 1 处理（此时本地兜底≈全局总量，集群下会放宽约 N 倍）。
     * 运行时真实值由 {@code tbl_api_rate_limit_setting.dsh_node_count} 驱动。
     */
    private int nodeCount = 1;

    /** Redis 不可用时的兜底类型。 */
    public enum Fallback {
        /** 数据库集中计数（集群一致）。 */
        DB,
        /** 进程内内存计数（零延迟，每节点独立，按 nodeCount 分摊）。 */
        LOCAL
    }
}
