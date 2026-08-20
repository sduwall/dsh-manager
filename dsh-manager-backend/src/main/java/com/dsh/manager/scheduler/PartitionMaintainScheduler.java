package com.dsh.manager.scheduler;

import com.dsh.manager.service.partition.PartitionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 分区维护定时任务（每天 02:00，ShedLock 单实例锁见 T17）。
 *
 * <p>调用 {@link PartitionService} 执行预建 / 清理 / p_max 监控；
 * 失败不抛异常（内部已捕获），统一 ERROR 日志便于告警。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PartitionMaintainScheduler {

    private final PartitionService partitionService;

    /**
     * 每天 02:00 执行分区维护（ShedLock 单实例锁，Redis 关闭时 NoOp 不限制）。
     */
    @Scheduled(cron = "0 0 2 * * ?", zone = "Asia/Shanghai")
    @SchedulerLock(name = "partition-maintain", lockAtMostFor = "30m")
    public void maintainPartitions() {
        try {
            String result = partitionService.maintain();
            log.info("[Partition] 分区维护完成: {}", result);
        } catch (Exception e) {
            log.error("[Partition] 分区维护异常 err={}", e.getMessage(), e);
        }
    }
}
