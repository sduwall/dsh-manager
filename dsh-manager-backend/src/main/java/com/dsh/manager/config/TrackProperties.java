package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 埋点系统配置（对应 {@code dsh.track.*}）。
 *
 * <p>纯 MySQL 实现，无内存队列 / MQ：上报接口直写 {@code tbl_track_events}，
 * 各业务消费任务按自增 id 增量消费并预聚合到各自 {@code tbl_xxx_dashboard} 业务展示表。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "dsh.track")
public class TrackProperties {

    /** 单次上报 batch 最大条数，超出直接拒绝（协议约定 20）。 */
    private int maxBatchSize = 20;

    /** 消费任务单批拉取行数，控制常驻内存恒定。 */
    private int consumeBatchSize = 20;

    /** 消费任务单次调度最多连续消费的批次数，避免长时间占用连接。 */
    private int consumeMaxLoops = 50;

    /** 原始埋点明细保留天数，超期由清理任务删除。 */
    private int retentionDays = 90;

    /** 清理任务单次 DELETE 行数，分批删除避免大事务。 */
    private int cleanBatchSize = 1000;

    /** SDK 配置接口的服务端本地缓存 TTL（配置低频变更）。 */
    private Duration configCacheTtl = Duration.ofMinutes(5);

    /** 看板数据源：LEGACY=原始日志表（tbl_plugin_/tbl_skill_），TRACK=埋点预聚合表（tbl_cap_）。 */
    private String dashboardSource = "LEGACY";

    /** 是否走埋点预聚合表提供看板数据。 */
    public boolean isDashboardFromTrack() {
        return "TRACK".equalsIgnoreCase(dashboardSource);
    }
}
