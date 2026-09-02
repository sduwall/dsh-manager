package com.dsh.manager.service.capability;

import com.dsh.manager.config.TrackProperties;
import com.dsh.manager.domain.dto.CapabilityFilter;
import com.dsh.manager.domain.vo.CapabilityActiveAggVO;
import com.dsh.manager.domain.vo.CapabilityDailyAggVO;
import com.dsh.manager.domain.vo.CapabilityDetailInfoVO;
import com.dsh.manager.domain.vo.CapabilityOverviewVO;
import com.dsh.manager.domain.vo.CapabilityPeriodAggVO;
import com.dsh.manager.domain.vo.CapabilityUseRatioAggVO;
import com.dsh.manager.domain.vo.InstallTrendResultVO;
import com.dsh.manager.repository.CapabilityMapper;
import com.dsh.manager.repository.CapabilityTrackMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

/**
 * 能力分析 Service 单元测试：环比/增长率计算、类型缺省、by-name 未命中。
 */
@ExtendWith(MockitoExtension.class)
class CapabilityServiceTest {

    @Mock
    private CapabilityMapper mapper;

    @Mock
    private CapabilityTrackMapper trackMapper;

    private CapabilityService service;

    @BeforeEach
    void setUp() {
        // 单测固定走 LEGACY 数据源（dashboard-source 默认值）
        service = new CapabilityService(mapper, trackMapper, new TrackProperties());
    }

    private static CapabilityDailyAggVO agg(long install, long invoke, int user) {
        CapabilityDailyAggVO a = new CapabilityDailyAggVO();
        a.setStatDate(LocalDate.now());
        a.setInstallCount(install);
        a.setInvokeCount(invoke);
        a.setUserCount(user);
        return a;
    }

    @Test
    void overview_聚合各周期并算出环比() {
        CapabilityFilter f = new CapabilityFilter();
        f.setType("PLUGIN");
        f.setRangeDays(7);

        when(mapper.countItems(eq("PLUGIN"), isNull())).thenReturn(12);

        CapabilityPeriodAggVO p = new CapabilityPeriodAggVO();
        p.setInstallCur(700);
        p.setInstallPrev(500);
        p.setInvokeCur(4200);
        p.setInvokePrev(3000);
        when(mapper.sumDailyRange(eq("PLUGIN"), isNull(), any(), any(), any(), any())).thenReturn(p);

        CapabilityActiveAggVO a = new CapabilityActiveAggVO();
        a.setActiveCur(12);
        a.setActivePrev(10);
        when(mapper.activeCountRange(eq("PLUGIN"), isNull(), any(), any(), any(), any())).thenReturn(a);

        CapabilityUseRatioAggVO u = new CapabilityUseRatioAggVO();
        u.setCur(92.4);
        u.setPrev(90.0);
        when(mapper.weightedUseRatioRange(eq("PLUGIN"), isNull(), any(), any(), any(), any())).thenReturn(u);

        CapabilityOverviewVO vo = service.overview(f);
        assertThat(vo.getCount()).isEqualTo(12);
        assertThat(vo.getInstallCount()).isEqualTo(700);
        assertThat(vo.getInvokeCount()).isEqualTo(4200);
        assertThat(vo.getUseRatio()).isEqualTo(92.4);
        assertThat(vo.getInstallWeekRatio()).isEqualTo(40.0);   // (700-500)/500*100
        assertThat(vo.getInvokeWeekRatio()).isEqualTo(40.0);   // (4200-3000)/3000*100
        assertThat(vo.getWeekRatio()).isEqualTo(20.0);         // (12-10)/10*100
        assertThat(vo.getUseRatioWeekRatio()).isEqualTo(2.7);  // (92.4-90)/90*100 四舍五入
    }

    @Test
    void installTrend_首点增长率0_后续按日环比() {
        CapabilityFilter f = new CapabilityFilter();
        f.setType("PLUGIN");
        f.setRangeDays(7);

        when(mapper.selectDailyTrend(eq("PLUGIN"), isNull(), any(), any()))
                .thenReturn(List.of(agg(10, 100, 5), agg(20, 200, 8), agg(15, 150, 6)));

        InstallTrendResultVO vo = service.installTrend(f, "installGrowth");
        assertThat(vo.getMetric()).isEqualTo("installGrowth");
        assertThat(vo.getItems()).hasSize(3);
        assertThat(vo.getItems().get(0).getInstallGrowth()).isEqualTo(0.0);
        assertThat(vo.getItems().get(1).getInstallGrowth()).isEqualTo(100.0); // (20-10)/10*100
        assertThat(vo.getItems().get(2).getInstallGrowth()).isEqualTo(-25.0); // (15-20)/20*100
    }

    @Test
    void detailByName_未命中返回null() {
        CapabilityFilter f = new CapabilityFilter();
        f.setType("PLUGIN");
        f.setName("不存在X");
        when(mapper.selectItemByName(eq("PLUGIN"), isNull(), eq("不存在X"))).thenReturn(null);

        CapabilityDetailInfoVO info = service.detailByName(f);
        assertThat(info).isNull();
    }

    @Test
    void type缺省归为PLUGIN() {
        CapabilityFilter f = new CapabilityFilter(); // type = null
        when(mapper.countItems(eq("PLUGIN"), isNull())).thenReturn(0);
        when(mapper.sumDailyRange(eq("PLUGIN"), isNull(), any(), any(), any(), any()))
                .thenReturn(new CapabilityPeriodAggVO());
        when(mapper.activeCountRange(eq("PLUGIN"), isNull(), any(), any(), any(), any()))
                .thenReturn(new CapabilityActiveAggVO());
        when(mapper.weightedUseRatioRange(eq("PLUGIN"), isNull(), any(), any(), any(), any()))
                .thenReturn(new CapabilityUseRatioAggVO());

        assertThat(service.overview(f).getType()).isEqualTo("PLUGIN");
    }
}
