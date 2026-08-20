package com.dsh.manager.service.partition;

import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.repository.PartitionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 分区维护服务测试：超期清理、p_max 告警。
 */
@ExtendWith(MockitoExtension.class)
class PartitionServiceTest {

    @Mock
    private PartitionMapper partitionMapper;
    @Mock
    private ClientReportProperties properties;

    private PartitionService service;

    @BeforeEach
    void setUp() {
        service = new PartitionService(partitionMapper, properties);
    }

    private Map<String, Object> partition(String name, long rows) {
        return Map.of(
                "PARTITION_NAME", name,
                "PARTITION_DESCRIPTION", "desc",
                "TABLE_ROWS", rows,
                "DATA_LENGTH", 1024L);
    }

    @Test
    void maintain_清理超期分区_p_max不删() {
        // 当前 2026-08，保留 3 个月 → cutoff=2026-05，p_202001 超期应 DROP
        when(properties.getLogRetentionMonths()).thenReturn(3);
        when(properties.getPartitionPrebuildMonths()).thenReturn(2);
        when(properties.getPmaxAlertRows()).thenReturn(1000L);
        when(partitionMapper.selectPartitions(anyString())).thenReturn(List.of(
                partition("p_202001", 10L),
                partition("p_202608", 200L),
                partition("p_max", 500L)));
        when(partitionMapper.dropPartition(anyString())).thenReturn(1);

        String report = service.maintain();

        assertThat(report).contains("p_202001");
        verify(partitionMapper).dropPartition(org.mockito.ArgumentMatchers.contains("p_202001"));
    }

    @Test
    void maintain_p_max行数超阈值_告警() {
        when(properties.getLogRetentionMonths()).thenReturn(3);
        when(properties.getPartitionPrebuildMonths()).thenReturn(2);
        when(properties.getPmaxAlertRows()).thenReturn(1000L);
        when(partitionMapper.selectPartitions(anyString())).thenReturn(List.of(
                partition("p_202608", 200L),
                partition("p_max", 50000L)));

        String report = service.maintain();

        assertThat(report).contains("p_max 告警");
    }
}
