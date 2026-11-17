package com.dsh.manager.service.query;

import com.dsh.manager.domain.dto.VersionStatsCondition;
import com.dsh.manager.domain.vo.ReleaseNoteVO;
import com.dsh.manager.domain.vo.VersionStatVO;
import com.dsh.manager.domain.vo.VersionStatsResultVO;
import com.dsh.manager.repository.ClientSessionReportMapper;
import com.dsh.manager.service.release.ReleaseNoteService;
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
 * 版本分布统计测试：设备口径占比、最新版本标记、流量合并、版本排序。
 */
@ExtendWith(MockitoExtension.class)
class StatsQueryServiceTest {

    @Mock
    private ClientSessionReportMapper mapper;

    @Mock
    private ReleaseNoteService releaseNoteService;

    private StatsQueryService service;

    @BeforeEach
    void setUp() {
        service = new StatsQueryService(mapper, releaseNoteService);
    }

    private static VersionStatVO device(String version, long devices, long online) {
        return new VersionStatVO(version, devices, online, 0, 0, false);
    }

    private static VersionStatVO session(String version, long sessions) {
        return new VersionStatVO(version, 0, 0, sessions, 0, false);
    }

    @Test
    void versionDistribution_占比按设备数而非会话数() {
        // 1.2.0：20 台设备但 20000 次会话；1.1.5：80 台设备仅 100 次会话
        when(mapper.selectDeviceVersionStats(any())).thenReturn(List.of(
                device("1.2.0", 20, 5), device("1.1.5", 80, 60)));
        when(mapper.selectSessionVersionStats(any())).thenReturn(List.of(
                session("1.2.0", 20000), session("1.1.5", 100)));
        when(releaseNoteService.latest()).thenReturn(null);

        VersionStatsResultVO result = service.versionDistribution(new VersionStatsCondition());

        // 占比按设备数：20/100=0.2、80/100=0.8（若误用会话数会是 0.995/0.005）
        VersionStatVO v120 = result.getList().stream()
                .filter(v -> v.getClientVersion().equals("1.2.0")).findFirst().orElseThrow();
        VersionStatVO v115 = result.getList().stream()
                .filter(v -> v.getClientVersion().equals("1.1.5")).findFirst().orElseThrow();
        assertThat(v120.getRatio()).isEqualTo(0.2);
        assertThat(v115.getRatio()).isEqualTo(0.8);
        // 会话次数按版本正确合并
        assertThat(v120.getSessionCount()).isEqualTo(20000);
        assertThat(v115.getSessionCount()).isEqualTo(100);
        // 汇总 KPI
        assertThat(result.getTotalDevices()).isEqualTo(100);
        assertThat(result.getOnlineDevices()).isEqualTo(65);
        assertThat(result.getSessionTotal()).isEqualTo(20100);
    }

    @Test
    void versionDistribution_按版本号倒序排列() {
        when(mapper.selectDeviceVersionStats(any())).thenReturn(List.of(
                device("1.1.5", 30, 0), device("1.10.0", 10, 0), device("1.2.0", 20, 0)));
        when(mapper.selectSessionVersionStats(any())).thenReturn(List.of());
        when(releaseNoteService.latest()).thenReturn(null);

        VersionStatsResultVO result = service.versionDistribution(new VersionStatsCondition());

        // semver 倒序：1.10.0 > 1.2.0 > 1.1.5（字典序会把 1.2.0 排在 1.10.0 前）
        assertThat(result.getList()).extracting(VersionStatVO::getClientVersion)
                .containsExactly("1.10.0", "1.2.0", "1.1.5");
    }

    @Test
    void versionDistribution_标记最新版本并计算覆盖率() {
        when(mapper.selectDeviceVersionStats(any())).thenReturn(List.of(
                device("1.2.0", 25, 0), device("1.1.5", 75, 0)));
        when(mapper.selectSessionVersionStats(any())).thenReturn(List.of());
        ReleaseNoteVO latest = new ReleaseNoteVO();
        latest.setVersion("1.2.0");
        when(releaseNoteService.latest()).thenReturn(latest);

        VersionStatsResultVO result = service.versionDistribution(new VersionStatsCondition());

        VersionStatVO v120 = result.getList().stream()
                .filter(v -> v.getClientVersion().equals("1.2.0")).findFirst().orElseThrow();
        VersionStatVO v115 = result.getList().stream()
                .filter(v -> v.getClientVersion().equals("1.1.5")).findFirst().orElseThrow();
        assertThat(v120.isLatest()).isTrue();
        assertThat(v115.isLatest()).isFalse();
        assertThat(result.getLatestVersion()).isEqualTo("1.2.0");
        assertThat(result.getLatestCoverageRatio()).isEqualTo(0.25);
    }

    @Test
    void versionDistribution_无最新发布版本_不标记不抛异常() {
        when(mapper.selectDeviceVersionStats(any())).thenReturn(List.of(device("1.2.0", 10, 3)));
        when(mapper.selectSessionVersionStats(any())).thenReturn(List.of());
        when(releaseNoteService.latest()).thenReturn(null);

        VersionStatsResultVO result = service.versionDistribution(new VersionStatsCondition());

        assertThat(result.getLatestVersion()).isNull();
        assertThat(result.getList().get(0).isLatest()).isFalse();
        assertThat(result.getLatestCoverageRatio()).isEqualTo(0.0);
    }

    @Test
    void versionDistribution_空列表_返回零值KPI() {
        when(mapper.selectDeviceVersionStats(any())).thenReturn(List.of());
        when(mapper.selectSessionVersionStats(any())).thenReturn(List.of());
        when(releaseNoteService.latest()).thenReturn(null);

        VersionStatsResultVO result = service.versionDistribution(new VersionStatsCondition());

        assertThat(result.getList()).isEmpty();
        assertThat(result.getTotalDevices()).isZero();
        assertThat(result.getOnlineDevices()).isZero();
        assertThat(result.getSessionTotal()).isZero();
        assertThat(result.getLatestCoverageRatio()).isEqualTo(0.0);
    }
}
