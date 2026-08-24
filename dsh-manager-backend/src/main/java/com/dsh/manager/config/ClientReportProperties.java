package com.dsh.manager.config;

import com.dsh.manager.domain.enums.DualWriteMode;
import com.dsh.manager.domain.enums.HeartbeatDetailMode;
import com.dsh.manager.domain.enums.OnlineDurationSource;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 客户端上报业务参数（{@code client.report.*}）。
 *
 * <p>对应需求第 9 节配置项；Duration 字段支持 {@code ms/s/m/h} 后缀绑定。
 * 心跳间隔/超时阈值/双写模式/采样率等支持热更新（配合配置中心），
 * 分区预建月数/保留期在下次定时任务执行时读取最新值。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "client.report")
public class ClientReportProperties {

    /** 心跳间隔；调大可降低明细量与上报压力。 */
    private Duration heartbeatInterval = Duration.ofMinutes(5);

    /** 在线超时判定阈值；调小更灵敏，调大容忍更久。 */
    private Duration timeoutThreshold = Duration.ofMinutes(15);

    /** 明细日志保留月数；分区清理任务据此 DROP 超期分区。 */
    private int logRetentionMonths = 3;

    /** 心跳明细模式：FULL 全量 / SAMPLED 采样。 */
    private HeartbeatDetailMode heartbeatDetailMode = HeartbeatDetailMode.FULL;

    /** SAMPLED 保留比例（如 "1/3" 表示每 3 次保留 1 次）；FULL 时忽略。 */
    private String heartbeatSampleRate = "1/3";

    /** 双写模式：SYNC 同事务 / ASYNC 异步队列。 */
    private DualWriteMode dualWriteMode = DualWriteMode.SYNC;

    /** 心跳早于登录补建容错开关；默认启用，避免丢失在线记录。 */
    private boolean tolerantHeartbeatBeforeLogin = true;

    /**
     * 在线时长来源：SERVER 服务端计算（默认）/ CLIENT 客户端上报。
     *
     * <p>SERVER 时忽略客户端 {@code onlineDuration}，按 loginTime 与端点时间计算；
     * CLIENT 时沿用上报值（兼容旧客户端），上报为空则回退服务端计算。
     */
    private OnlineDurationSource onlineDurationSource = OnlineDurationSource.SERVER;

    /** 预建未来分区月数。 */
    private int partitionPrebuildMonths = 2;

    /** 会话明细时序查询单会话最大返回条数（查询接口大查询保护）。 */
    private int timelineMaxRows = 5000;

    /** 异步双写队列批大小（ASYNC 模式生效）。 */
    private int asyncBatchSize = 200;

    /** 异步双写刷新间隔（ASYNC 模式生效）。 */
    private Duration asyncFlushInterval = Duration.ofSeconds(1);

    /** p_max 行数告警阈值（分区维护任务监控）。 */
    private long pmaxAlertRows = 1000L;

    /**
     * 解析采样率分母（如 "1/3" → 3）。返回 0 表示无法解析，按全量处理。
     */
    public int sampleDenominator() {
        if (heartbeatSampleRate == null || !heartbeatSampleRate.contains("/")) {
            return 0;
        }
        try {
            String[] parts = heartbeatSampleRate.split("/");
            return Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            return 0;
        }
    }

    /**
     * 解析采样率分子（如 "1/3" → 1）。返回 0 表示无法解析。
     */
    public int sampleNumerator() {
        if (heartbeatSampleRate == null || !heartbeatSampleRate.contains("/")) {
            return 0;
        }
        try {
            String[] parts = heartbeatSampleRate.split("/");
            return Integer.parseInt(parts[0].trim());
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            return 0;
        }
    }
}
