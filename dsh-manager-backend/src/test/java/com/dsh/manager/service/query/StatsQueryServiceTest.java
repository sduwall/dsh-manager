package com.dsh.manager.service.query;

import com.dsh.manager.domain.dto.VersionStatsCondition;
import com.dsh.manager.domain.vo.VersionStatVO;
import com.dsh.manager.repository.ClientSessionReportMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 版本分布统计测试：占比计算。
 */
@ExtendWith(MockitoExtension.class)
class StatsQueryServiceTest {

    @Mock
    private ClientSessionReportMapper mapper;

    private StatsQueryService service;

    @BeforeEach
    void setUp() {
        service = new StatsQueryService(mapper);
    }

    @Test
    void versionDistribution_计算占比() {
        VersionStatVO v1 = new VersionStatVO("1.2.0", 15000, 20000, 0);
        VersionStatVO v2 = new VersionStatVO("1.1.5", 5000, 6000, 0);
        when(mapper.selectVersionStats(any())).thenReturn(List.of(v1, v2));

        List<VersionStatVO> result = service.versionDistribution(new VersionStatsCondition());

        // 26000 总量：20000/26000 ≈ 0.769，6000/26000 ≈ 0.231
        assertThat(result.get(0).getRatio()).isEqualTo(0.769);
        assertThat(result.get(1).getRatio()).isEqualTo(0.231);
    }

    @Test
    void versionDistribution_空列表_不抛异常() {
        when(mapper.selectVersionStats(any())).thenReturn(List.of());
        assertThat(service.versionDistribution(new VersionStatsCondition())).isEmpty();
    }
}
