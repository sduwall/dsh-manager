package com.dsh.manager.service.log;

import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.entity.ClientSessionReportLog;
import com.dsh.manager.domain.enums.DualWriteMode;
import com.dsh.manager.repository.ClientSessionReportLogMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * ASYNC 模式明细写入器：明细经本地队列异步批量落库，主表实时性优先、明细最终一致。
 *
 * <p>行为：
 * <ul>
 *   <li>{@link #write}：入队；队列满（容量 10000）时降级同步落库并 WARN，不阻塞上报主链路。</li>
 *   <li>{@link #flush}：定时批量 drain（批大小 {@code client.report.async-batch-size}，
 *       刷新间隔 {@code client.report.async-flush-interval}）；批量失败回退单条逐写。</li>
 *   <li>{@link #flushRemaining}：应用关闭前 flush 队列残余。</li>
 * </ul>
 * 批量写通过 {@link TransactionTemplate} 声明式事务，避免 @Scheduled 自调用事务失效。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AsyncReportLogWriter implements ReportLogWriter {

    private static final int QUEUE_CAPACITY = 10000;

    private final ClientSessionReportLogMapper logMapper;
    private final ClientReportProperties properties;
    private final TransactionTemplate transactionTemplate;

    private final BlockingQueue<ClientSessionReportLog> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);

    @Override
    public DualWriteMode supports() {
        return DualWriteMode.ASYNC;
    }

    @Override
    public void write(ClientSessionReportLog entity) {
        if (!queue.offer(entity)) {
            // 队列满：降级同步落库，保证明细不丢
            log.warn("[AsyncWriter] 队列已满(容量={})，降级同步落库 sessionId={}", QUEUE_CAPACITY, entity.getSessionId());
            insertSync(entity);
        }
    }

    /**
     * 定时批量 flush（刷新间隔可配，默认 1s）。
     */
    @Scheduled(fixedDelayString = "#{@clientReportProperties.getAsyncFlushInterval().toMillis()}")
    public void flush() {
        int batchSize = Math.max(1, properties.getAsyncBatchSize());
        List<ClientSessionReportLog> batch = new ArrayList<>(batchSize);
        queue.drainTo(batch, batchSize);
        if (batch.isEmpty()) {
            return;
        }
        try {
            transactionTemplate.executeWithoutResult(status -> logMapper.batchInsert(batch));
        } catch (Exception e) {
            log.error("[AsyncWriter] 批量写入失败(条数={})，回退单条逐写 err={}", batch.size(), e.getMessage(), e);
            for (ClientSessionReportLog item : batch) {
                insertSync(item);
            }
        }
    }

    /**
     * 应用关闭前 flush 队列残余，避免丢失。
     */
    @PreDestroy
    public void flushRemaining() {
        List<ClientSessionReportLog> remaining = new ArrayList<>();
        queue.drainTo(remaining);
        if (remaining.isEmpty()) {
            return;
        }
        log.info("[AsyncWriter] 关闭前 flush 残余明细 {} 条", remaining.size());
        try {
            transactionTemplate.executeWithoutResult(status -> logMapper.batchInsert(remaining));
        } catch (Exception e) {
            log.error("[AsyncWriter] 关闭前批量写入失败(条数={})，回退单条逐写 err={}", remaining.size(), e.getMessage(), e);
            for (ClientSessionReportLog item : remaining) {
                insertSync(item);
            }
        }
    }

    /** 单条同步落库（队列满/批量失败降级路径），失败仅记 ERROR，不阻断上报主链路。 */
    private void insertSync(ClientSessionReportLog entity) {
        try {
            transactionTemplate.executeWithoutResult(status -> logMapper.insertLog(entity));
        } catch (Exception e) {
            log.error("[AsyncWriter] 降级同步落库失败 sessionId={} err={}", entity.getSessionId(), e.getMessage(), e);
        }
    }
}
