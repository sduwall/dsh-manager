package com.dsh.manager.service.log;

import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.entity.ClientSessionReportLog;
import com.dsh.manager.domain.enums.DualWriteMode;
import com.dsh.manager.repository.ClientSessionReportLogMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ASYNC 异步写入器测试：批量 flush、队列满降级同步落库。
 */
@ExtendWith(MockitoExtension.class)
class AsyncReportLogWriterTest {

    @Mock
    private ClientSessionReportLogMapper logMapper;
    @Mock
    private ClientReportProperties properties;
    @Mock
    private TransactionTemplate transactionTemplate;

    private AsyncReportLogWriter writer;

    @BeforeEach
    void setUp() {
        writer = new AsyncReportLogWriter(logMapper, properties, transactionTemplate);
    }

    private ClientSessionReportLog log(long id) {
        ClientSessionReportLog l = new ClientSessionReportLog();
        l.setSessionId(id);
        l.setClientId("client-" + id);
        return l;
    }

    @Test
    void supports_返回ASYNC() {
        assertThat(writer.supports()).isEqualTo(DualWriteMode.ASYNC);
    }

    @Test
    void write_入队不立即落库() {
        writer.write(log(1L));
        verify(logMapper, never()).insertLog(any());
        verify(logMapper, never()).batchInsert(any());
    }

    @Test
    void flush_批量落库() {
        when(properties.getAsyncBatchSize()).thenReturn(200);
        // 让 executeWithoutResult 真正执行 consumer
        doAnswer(invocation -> {
            java.util.function.Consumer<?> consumer = invocation.getArgument(0);
            consumer.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        writer.write(log(1L));
        writer.write(log(2L));
        writer.flush();

        verify(logMapper).batchInsert(any());
    }

    @Test
    void flush_队列空_不落库() {
        writer.flush();
        verify(logMapper, never()).batchInsert(any());
    }

    @Test
    void write_队列满_降级同步落库() throws Exception {
        doAnswer(invocation -> {
            java.util.function.Consumer<?> consumer = invocation.getArgument(0);
            consumer.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        // 填满队列容量 10000
        java.lang.reflect.Field queueField = AsyncReportLogWriter.class.getDeclaredField("queue");
        queueField.setAccessible(true);
        java.util.concurrent.BlockingQueue<ClientSessionReportLog> queue =
                (java.util.concurrent.BlockingQueue<ClientSessionReportLog>) queueField.get(writer);
        for (int i = 0; i < 10000; i++) {
            queue.offer(log(1000L + i));
        }

        AtomicInteger inserted = new AtomicInteger();
        when(logMapper.insertLog(any())).thenAnswer(invocation -> {
            inserted.incrementAndGet();
            return 1;
        });

        writer.write(log(99999L));

        assertThat(inserted.get()).isEqualTo(1);
    }
}
