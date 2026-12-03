package com.dsh.manager.service.audit;

import com.dsh.manager.config.AuditProperties;
import com.dsh.manager.domain.entity.AuditLog;
import com.dsh.manager.repository.AuditLogMapper;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 审计写入器：有界队列 + 定时批量落库。
 *
 * <p>动机：审计是「每个非 GET 请求都写一条」的高频旁路。此前在请求线程里直接 insert，
 * 每个写操作都要多等一次数据库往返，还会和业务事务抢连接。现在业务线程只做入队，
 * 由独立线程定期批量写入。
 *
 * <p>可靠性取舍（宁可多写，不可丢）：
 * <ul>
 *   <li>队列满：降级同步写，并限频告警（每 100 次提示一次，避免日志刷屏）；</li>
 *   <li>批量失败：回退单条逐写，失败只记 ERROR；</li>
 *   <li>应用关闭：flush 残余，避免重启丢审计。</li>
 * </ul>
 */
@Slf4j
@Component
public class AsyncAuditWriter {

    private final AuditLogMapper auditLogMapper;
    private final AuditProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final BlockingQueue<AuditLog> queue;

    /** 队列满告警限频计数。 */
    private final AtomicLong overflowCount = new AtomicLong();

    public AsyncAuditWriter(AuditLogMapper auditLogMapper, AuditProperties properties,
                            TransactionTemplate transactionTemplate) {
        this.auditLogMapper = auditLogMapper;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.queue = new ArrayBlockingQueue<>(Math.max(100, properties.getQueueCapacity()));
    }

    /** 入队；未开启异步或队列满时退化为同步写入。 */
    public void write(AuditLog entry) {
        if (entry == null) {
            return;
        }
        if (!properties.isAsyncEnabled()) {
            insertSync(entry);
            return;
        }
        if (!queue.offer(entry)) {
            long n = overflowCount.incrementAndGet();
            if (n == 1 || n % 100 == 0) {
                log.warn("[Audit] 队列已满(容量={}, 累计降级 {} 次)，同步落库 {} {}",
                        queue.size(), n, entry.getRequestMethod(), entry.getRequestUri());
            }
            insertSync(entry);
        }
    }

    /** 当前积压条数（运行状态页展示）。 */
    public int backlog() {
        return queue.size();
    }

    @Scheduled(fixedDelayString = "${audit.flush-interval-ms:1000}")
    public void flush() {
        if (queue.isEmpty()) {
            return;
        }
        int batchSize = Math.max(1, properties.getBatchSize());
        List<AuditLog> batch = new ArrayList<>(batchSize);
        queue.drainTo(batch, batchSize);
        if (batch.isEmpty()) {
            return;
        }
        try {
            transactionTemplate.executeWithoutResult(status -> {
                for (AuditLog row : batch) {
                    auditLogMapper.insert(row);
                }
            });
        } catch (Exception e) {
            log.error("[Audit] 批量写入失败(条数={})，回退单条逐写 err={}", batch.size(), e.getMessage());
            for (AuditLog row : batch) {
                insertSync(row);
            }
        }
    }

    @PreDestroy
    public void flushRemaining() {
        List<AuditLog> remaining = new ArrayList<>();
        queue.drainTo(remaining);
        if (remaining.isEmpty()) {
            return;
        }
        log.info("[Audit] 关闭前 flush 残余审计 {} 条", remaining.size());
        try {
            transactionTemplate.executeWithoutResult(status -> {
                for (AuditLog row : remaining) {
                    auditLogMapper.insert(row);
                }
            });
        } catch (Exception e) {
            for (AuditLog row : remaining) {
                insertSync(row);
            }
        }
    }

    private void insertSync(AuditLog entry) {
        try {
            auditLogMapper.insert(entry);
        } catch (Exception e) {
            log.warn("[Audit] 同步写审计失败（不影响业务）：{} {}", entry.getRequestMethod(),
                    entry.getRequestUri(), e);
        }
    }
}
