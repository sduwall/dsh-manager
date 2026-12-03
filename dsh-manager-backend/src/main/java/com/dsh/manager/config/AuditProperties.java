package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 审计日志运行参数。
 *
 * <p>{@code async-enabled=true} 时审计走有界队列批量落库，业务请求不再为「写审计」多等一次
 * 数据库往返；队列满或批量失败自动降级为同步单条写入，保证不丢。关闭后回到同步写入，
 * 便于排查「审计写入与业务事务先后顺序」相关的疑难问题。
 *
 * <p>{@code retention-days=0} 表示不清理（默认）。开启后每天凌晨按 {@code retention-cron}
 * 删除早于该天数的记录——审计表只追加不删除，长期不清理会一直涨。
 */
@Data
@Component
@ConfigurationProperties(prefix = "audit")
public class AuditProperties {

    /** 是否异步批量落库。 */
    private boolean asyncEnabled = true;

    /** 队列容量；满了降级同步写。 */
    private int queueCapacity = 20000;

    /** 单批最多写入条数。 */
    private int batchSize = 200;

    /** 批量落库间隔（毫秒）。 */
    private long flushIntervalMs = 1000;

    /** 保留天数；<=0 表示永久保留。 */
    private int retentionDays = 0;

    /** 清理任务 cron（默认每天 03:30）。 */
    private String retentionCron = "0 30 3 * * ?";

    /** 导出最大行数，防止一次导出把库拖死。 */
    private int exportMaxRows = 20000;
}
