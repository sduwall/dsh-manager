package com.dsh.manager.scheduler;

import com.dsh.manager.service.track.CapabilityTrackConsumer;
import com.dsh.manager.service.track.FeedbackTrackConsumer;
import com.dsh.manager.service.track.TrackService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 埋点定时任务：业务消费聚合 + 原始明细过期清理。
 *
 * <p>每个业务一个独立的消费方法，互不影响；新增业务只需新增消费任务 + 业务展示表，
 * 埋点上报链路无需改动。任务加 ShedLock 分布式锁，多实例部署下同一时刻只有一个实例执行。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TrackScheduler {

    private final CapabilityTrackConsumer capabilityTrackConsumer;
    private final FeedbackTrackConsumer feedbackTrackConsumer;
    private final TrackService trackService;

    /**
     * 技能/插件业务消费聚合，每 1 分钟一次。
     *
     * <p>按位点增量消费，单批 20 行，常驻内存恒定；异常只记录日志不抛出，
     * 位点未推进，下次调度自动重试。
     */
    @Scheduled(fixedDelay = 60_000L)
    @SchedulerLock(name = "track-capability-consume", lockAtMostFor = "10m")
    public void consumeCapability() {
        try {
            capabilityTrackConsumer.consume();
        } catch (Exception e) {
            log.error("[Track] 技能/插件消费聚合异常 err={}", e.getMessage(), e);
        }
    }

    /**
     * 用户反馈业务消费聚合，每 1 分钟一次。
     *
     * <p>解析结果写回既有 {@code tbl_feedback}，幂等由 fingerprint 唯一索引兜底。
     */
    @Scheduled(fixedDelay = 60_000L)
    @SchedulerLock(name = "track-feedback-consume", lockAtMostFor = "10m")
    public void consumeFeedback() {
        try {
            feedbackTrackConsumer.consume();
        } catch (Exception e) {
            log.error("[Track] 用户反馈消费聚合异常 err={}", e.getMessage(), e);
        }
    }

    /**
     * 原始埋点明细过期清理，每天 03:10 执行（避开分区维护 02:00）。
     */
    @Scheduled(cron = "0 10 3 * * ?", zone = "Asia/Shanghai")
    @SchedulerLock(name = "track-clean-expired", lockAtMostFor = "30m")
    public void cleanExpired() {
        try {
            trackService.cleanExpired();
        } catch (Exception e) {
            log.error("[Track] 埋点明细清理异常 err={}", e.getMessage(), e);
        }
    }
}
