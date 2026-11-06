package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 通用配置字典的规模化同步参数（{@code dsh.general-setting.*}）。
 *
 * <p>DB（tbl_dict + tbl_dict_version + tbl_dict_his）是唯一权威源，Redis 全程可选：
 * <ul>
 *   <li>版本探测：各节点高频读 tbl_dict_version 单行，落后才拉增量；</li>
 *   <li>广播唤醒：Redis Pub/Sub 只发版本号，毫秒级触发；</li>
 *   <li>Redis 只读快照：冷启动时按版本复用，避免所有节点同时全表扫 DB；</li>
 *   <li>本地文件快照：DB / Redis 都不可用时降级启动。</li>
 * </ul>
 * {@code redis.enabled=false} 时订阅容器与 Redis 实现都不装配，集群靠版本探测照常收敛。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "dsh.general-setting")
public class GeneralSettingProperties {

    /** 配置变更后通知各实例即时重载的频道（消息体只有版本号）。 */
    private String redisChannel = "dsh:general-setting:refresh";

    /**
     * 兼容旧配置：早期版本用它做全量重载周期，现已由 fullSyncInterval 取代。
     * 保留仅为避免旧 application-*.yml 报未知字段，代码不再读取。
     */
    @Deprecated
    private Duration refreshInterval = Duration.ofMinutes(2);

    /** 版本探测周期：只读 tbl_dict_version 一行，成本极低，可高频。 */
    private Duration versionProbeInterval = Duration.ofSeconds(15);

    /** 版本探测的随机抖动上限（毫秒）：错开各节点，避免同时打 DB。 */
    private Long probeJitterMillis = 1500L;

    /** 全量校对周期：修正任何增量遗漏（如历史被清理、节点长期离线）。 */
    private Duration fullSyncInterval = Duration.ofMinutes(10);

    /** 收到广播后延迟应用的最大随机抖动（毫秒）：消除多节点同时回源的惊群。 */
    private Long applyJitterMillis = 200L;

    /** 本地文件快照路径：启动降级用，刷新成功后异步原子覆盖。 */
    private String snapshotPath = "data/general-setting-snapshot.json";

    /** Redis 中保存当前版本号的键。 */
    private String redisVersionKey = "dsh:general-setting:version";

    /** Redis 只读快照键前缀，完整键为前缀 + version。 */
    private String redisSnapshotKeyPrefix = "dsh:general-setting:snapshot:";

    /** Redis 只读快照 TTL；过期后节点自然回源 DB。 */
    private Duration redisSnapshotTtl = Duration.ofHours(1);

    /** 变更历史单页默认条数。 */
    private Integer defaultHistoryPageSize = 50;

    /** 变更历史单页上限，防止一次拉走全部历史。 */
    private Integer maxHistoryPageSize = 200;
}
