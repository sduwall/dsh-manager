package com.dsh.manager.service.capability;

import com.dsh.manager.domain.dto.CapabilityDetailQuery;
import com.dsh.manager.domain.dto.CapabilityFilter;
import com.dsh.manager.domain.dto.CapabilityUsageUpload;
import com.dsh.manager.domain.vo.CapabilityInstalledAggVO;
import com.dsh.manager.domain.vo.CapabilityDailyAggVO;
import com.dsh.manager.domain.vo.CapabilityDetailInfoVO;
import com.dsh.manager.domain.vo.CapabilityOverviewVO;
import com.dsh.manager.domain.vo.CapabilityPeriodAggVO;
import com.dsh.manager.domain.vo.CapabilityUseRatioAggVO;
import com.dsh.manager.domain.vo.CapabilityTenantResultVO;
import com.dsh.manager.domain.vo.DistributionBucketVO;
import com.dsh.manager.domain.vo.DistributionResultVO;
import com.dsh.manager.domain.vo.InstallTrendResultVO;
import com.dsh.manager.domain.vo.TrendItemVO;
import com.dsh.manager.repository.CapabilityMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 能力分析 Service 单元测试：环比/增长率计算、类型缺省、by-name 未命中、趋势补零。
 */
@ExtendWith(MockitoExtension.class)
class CapabilityServiceTest {

    @Mock
    private CapabilityMapper mapper;

    private CapabilityService service;

    @BeforeEach
    void setUp() {
        service = new CapabilityService(mapper);
    }

    private static CapabilityDailyAggVO agg(LocalDate date, long install, long invoke, int user) {
        CapabilityDailyAggVO a = new CapabilityDailyAggVO();
        a.setStatDate(date);
        a.setInstallCount(install);
        a.setInvokeCount(invoke);
        a.setUserCount(user);
        return a;
    }

    /** 同上，额外指定安装去重用户数（installUserCount），用于安装趋势口径校验。 */
    private static CapabilityDailyAggVO agg(LocalDate date, long install, long invoke,
                                            int invokeUser, int installUser) {
        CapabilityDailyAggVO a = agg(date, install, invoke, invokeUser);
        a.setInstallUserCount(installUser);
        return a;
    }

    /** 固定窗口：2026-09-01 ~ 2026-09-03（上一周期 2026-08-29 ~ 2026-08-31） */
    private static CapabilityFilter filter() {
        CapabilityFilter f = new CapabilityFilter();
        f.setType("PLUGIN");
        f.setStartTime("2026-09-01");
        f.setEndTime("2026-09-03");
        return f;
    }

    @Test
    void overview_聚合各周期并算出环比() {
        CapabilityFilter f = filter();

        CapabilityInstalledAggVO a = new CapabilityInstalledAggVO();
        a.setInstalledCur(12);
        a.setInstalledPrev(10);
        when(mapper.installedItemCountRange(eq("PLUGIN"), isNull(), isNull(), any(), any(), any(), isNull())).thenReturn(a);

        CapabilityPeriodAggVO inst = new CapabilityPeriodAggVO();
        inst.setInstallCur(700);
        inst.setInstallPrev(500);
        when(mapper.sumInstallRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull())).thenReturn(inst);

        CapabilityPeriodAggVO inv = new CapabilityPeriodAggVO();
        inv.setInvokeCur(4200);
        inv.setInvokePrev(3000);
        when(mapper.sumInvokeRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull())).thenReturn(inv);

        CapabilityUseRatioAggVO u = new CapabilityUseRatioAggVO();
        u.setCur(92.4);
        u.setPrev(90.0);
        when(mapper.installSuccessRatioRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull())).thenReturn(u);

        CapabilityOverviewVO vo = service.overview(f);
        assertThat(vo.getCount()).isEqualTo(12);
        assertThat(vo.getInstallCount()).isEqualTo(700);
        assertThat(vo.getInvokeCount()).isEqualTo(4200);
        assertThat(vo.getUseRatio()).isEqualTo(92.4);
        assertThat(vo.getInstallWeekRatio()).isEqualTo(40.0);   // (700-500)/500*100
        assertThat(vo.getInvokeWeekRatio()).isEqualTo(40.0);   // (4200-3000)/3000*100
        assertThat(vo.getWeekRatio()).isEqualTo(20.0);         // (12-10)/10*100
        // 成功率用百分点差，不是相对增长率：92.4 - 90.0 = 2.4（旧实现的相对增长率会是 2.7）
        assertThat(vo.getUseRatioWeekRatio()).isEqualTo(2.4);
    }

    @Test
    void overview_两期都无数据时补0而非标记新增() {
        CapabilityFilter f = filter();

        CapabilityInstalledAggVO a = new CapabilityInstalledAggVO();
        a.setInstalledCur(5);
        a.setInstalledPrev(0);
        when(mapper.installedItemCountRange(eq("PLUGIN"), isNull(), isNull(), any(), any(), any(), isNull())).thenReturn(a);

        CapabilityPeriodAggVO inst = new CapabilityPeriodAggVO();
        inst.setInstallCur(50);
        inst.setInstallPrev(0);
        when(mapper.sumInstallRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull())).thenReturn(inst);

        CapabilityPeriodAggVO inv = new CapabilityPeriodAggVO();
        inv.setInvokeCur(0);
        inv.setInvokePrev(0);
        when(mapper.sumInvokeRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull())).thenReturn(inv);

        when(mapper.installSuccessRatioRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull()))
                .thenReturn(new CapabilityUseRatioAggVO());

        CapabilityOverviewVO vo = service.overview(f);
        // 上期 0 → 本期 >0：无法计算增长率，返回 null（前端显示「新增」），不能是 0.0
        assertThat(vo.getWeekRatio()).isNull();
        assertThat(vo.getInstallWeekRatio()).isNull();
        // 上期 0 且本期 0：两期都没数据，语义是持平 = 0.0，不能显示「新增」
        assertThat(vo.getInvokeWeekRatio()).isEqualTo(0.0);
        // 成功率无记录：补 0.0 展示（前端要求时间范围内无数据显示 0，不能显示 '-'）
        assertThat(vo.getUseRatio()).isEqualTo(0.0);
        // 两期成功率都无记录：百分点差 0.0
        assertThat(vo.getUseRatioWeekRatio()).isEqualTo(0.0);
    }

    /**
     * 成功率环比必须是百分点差而非相对增长率，且三种周期（较上周/较上月/自定义区间）口径一致。
     * 92.4 → 90.0 记为 -2.4 个百分点；若误用相对增长率会得到 -2.6%。
     */
    @Test
    void overview_成功率环比用百分点差() {
        CapabilityFilter f = filter();
        when(mapper.installedItemCountRange(eq("PLUGIN"), isNull(), isNull(), any(), any(), any(), isNull()))
                .thenReturn(new CapabilityInstalledAggVO());
        when(mapper.sumInstallRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull()))
                .thenReturn(new CapabilityPeriodAggVO());
        when(mapper.sumInvokeRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull()))
                .thenReturn(new CapabilityPeriodAggVO());

        CapabilityUseRatioAggVO u = new CapabilityUseRatioAggVO();
        u.setCur(90.0);
        u.setPrev(92.4);
        when(mapper.installSuccessRatioRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull())).thenReturn(u);

        assertThat(service.overview(f).getUseRatioWeekRatio()).isEqualTo(-2.4);
    }

    @Test
    void detailByName_透传调用成功率() {
        CapabilityFilter f = new CapabilityFilter();
        f.setType("PLUGIN");
        f.setName("终端防火墙");

        com.dsh.manager.domain.vo.CapabilityItemBaseVO base = new com.dsh.manager.domain.vo.CapabilityItemBaseVO();
        base.setUseRatio(96.1);
        base.setInvokeSuccessRatio(92.5);
        when(mapper.selectItemByName(eq("PLUGIN"), isNull(), eq("终端防火墙"), isNull(), any(), any(), isNull())).thenReturn(base);
        when(mapper.selectItemDaily(isNull(), eq("PLUGIN"), any(), any(), isNull())).thenReturn(List.of());

        CapabilityDetailInfoVO info = service.detailByName(f);
        assertThat(info).isNotNull();
        assertThat(info.getUseRatio()).isEqualTo(96.1);
        // 调用成功率必须透传到前端，旧版本明细里只有安装成功率
        assertThat(info.getInvokeSuccessRatio()).isEqualTo(92.5);
    }

    @Test
    void installTrend_缺失日期补零且增长率按自然次日计算() {
        CapabilityFilter f = filter();
        // 只返回 09-01 与 09-03 两天，09-02 缺失
        when(mapper.selectDailyTrend(eq("PLUGIN"), isNull(), any(), any(), isNull()))
                .thenReturn(List.of(
                        agg(LocalDate.of(2026, 9, 1), 10, 100, 5),
                        agg(LocalDate.of(2026, 9, 3), 15, 150, 6)));

        InstallTrendResultVO vo = service.installTrend(f, "installGrowth");
        assertThat(vo.getMetric()).isEqualTo("installGrowth");
        // 补零后必须正好是窗口的 3 天，缺数据的 09-02 为 0
        assertThat(vo.getItems()).hasSize(3);
        assertThat(vo.getItems().get(0).getDate()).isEqualTo("2026-09-01");
        assertThat(vo.getItems().get(1).getDate()).isEqualTo("2026-09-02");
        assertThat(vo.getItems().get(2).getDate()).isEqualTo("2026-09-03");

        List<TrendItemVO> items = vo.getItems();
        assertThat(items.get(0).getInstallCount()).isEqualTo(10);
        assertThat(items.get(1).getInstallCount()).isZero();
        assertThat(items.get(2).getInstallCount()).isEqualTo(15);
        assertThat(items.get(0).getInstallGrowth()).isEqualTo(0.0);      // 首点无前值
        assertThat(items.get(1).getInstallGrowth()).isEqualTo(-100.0);   // (0-10)/10*100
        // 若不补零，这里会拿 09-03 与 09-01 相比得到 +50；补零后正确为「无前值→新增」
        assertThat(items.get(2).getInstallGrowth()).isNull();
    }

    /**
     * 安装分布-INSTALL_TREND 的 userCount 必须取「安装成功去重用户数」（installUserCount），
     * 而不是「调用去重用户数」（userCount）——前端 Y 轴标注的是「安装用户数」。
     * 早期版本错取 userCount，图表语义与标题不符。
     */
    @Test
    void distribution_安装趋势用安装用户数而非调用用户数() {
        CapabilityFilter f = filter();
        // 刻意让两个口径不同：调用用户 50/60/70，安装用户 5/6/7
        when(mapper.selectDailyTrend(eq("PLUGIN"), isNull(), any(), any(), isNull()))
                .thenReturn(List.of(
                        agg(LocalDate.of(2026, 9, 1), 10, 100, 50, 5),
                        agg(LocalDate.of(2026, 9, 2), 12, 120, 60, 6),
                        agg(LocalDate.of(2026, 9, 3), 15, 150, 70, 7)));

        DistributionResultVO vo = service.distribution(f, "INSTALL_TREND");

        assertThat(vo.getMetric()).isEqualTo("INSTALL_TREND");
        assertThat(vo.getBuckets()).hasSize(3);
        // userCount 必须是安装用户数 5/6/7，绝不能是调用用户数 50/60/70
        assertThat(vo.getBuckets()).extracting(DistributionBucketVO::getUserCount)
                .containsExactly(5, 6, 7);
        // installCount 仍为当日安装操作数
        assertThat(vo.getBuckets()).extracting(DistributionBucketVO::getInstallCount)
                .containsExactly(10, 12, 15);
    }

    @Test
    void detailByName_未命中返回null() {
        CapabilityFilter f = new CapabilityFilter();
        f.setType("PLUGIN");
        f.setName("不存在X");
        when(mapper.selectItemByName(eq("PLUGIN"), isNull(), eq("不存在X"), isNull(), any(), any(), isNull())).thenReturn(null);

        CapabilityDetailInfoVO info = service.detailByName(f);
        assertThat(info).isNull();
    }

    @Test
    void type缺省归为PLUGIN() {
        CapabilityFilter f = new CapabilityFilter(); // type = null
        when(mapper.installedItemCountRange(eq("PLUGIN"), isNull(), isNull(), any(), any(), any(), isNull()))
                .thenReturn(new CapabilityInstalledAggVO());
        when(mapper.sumInstallRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull()))
                .thenReturn(new CapabilityPeriodAggVO());
        when(mapper.sumInvokeRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull()))
                .thenReturn(new CapabilityPeriodAggVO());
        when(mapper.installSuccessRatioRange(eq("PLUGIN"), isNull(), any(), any(), any(), isNull()))
                .thenReturn(new CapabilityUseRatioAggVO());

        assertThat(service.overview(f).getType()).isEqualTo("PLUGIN");
    }

    @Test
    void tenants_返回真实租户而非写死示例() {
        when(mapper.selectTenantOptions()).thenReturn(List.of("tenant_real_1", "tenant_real_2"));

        CapabilityTenantResultVO vo = service.tenants();

        // 首项固定为「全部租户」
        assertThat(vo.getList().get(0).getId()).isEqualTo("");
        assertThat(vo.getList().get(0).getName()).isEqualTo("全部租户");
        // 不含早期写死的示例租户
        assertThat(vo.getList()).noneMatch(t -> "t_001".equals(t.getId()) || "t_002".equals(t.getId()));
        // 包含真实查询到的租户（id 与 name 均为 tenant_id 原值）
        assertThat(vo.getList()).anyMatch(t -> "tenant_real_1".equals(t.getId()) && "tenant_real_1".equals(t.getName()));
        assertThat(vo.getList()).anyMatch(t -> "tenant_real_2".equals(t.getId()));
        // 确实走了真实查询，而非内部写死列表
        verify(mapper).selectTenantOptions();
    }

    /**
     * 「安装环境」下拉选中具体环境时，profile 必须精确透传给全部 4 个 overview 统计方法；
     * 不传（null = 全部）的语义已由上面各用例的 isNull() 断言覆盖。
     */
    @Test
    void overview_安装环境精确透传各统计方法() {
        CapabilityFilter f = filter();
        f.setProfile("web");
        when(mapper.installedItemCountRange(any(), any(), any(), any(), any(), any(), eq("web")))
                .thenReturn(new CapabilityInstalledAggVO());
        when(mapper.sumInstallRange(any(), any(), any(), any(), any(), eq("web")))
                .thenReturn(new CapabilityPeriodAggVO());
        when(mapper.sumInvokeRange(any(), any(), any(), any(), any(), eq("web")))
                .thenReturn(new CapabilityPeriodAggVO());
        when(mapper.installSuccessRatioRange(any(), any(), any(), any(), any(), eq("web")))
                .thenReturn(new CapabilityUseRatioAggVO());

        service.overview(f);

        verify(mapper).installedItemCountRange(eq("PLUGIN"), isNull(), isNull(),
                any(LocalDate.class), any(LocalDate.class), any(LocalDate.class), eq("web"));
        verify(mapper).sumInstallRange(eq("PLUGIN"), isNull(),
                any(LocalDate.class), any(LocalDate.class), any(LocalDate.class), eq("web"));
        verify(mapper).sumInvokeRange(eq("PLUGIN"), isNull(),
                any(LocalDate.class), any(LocalDate.class), any(LocalDate.class), eq("web"));
        verify(mapper).installSuccessRatioRange(eq("PLUGIN"), isNull(),
                any(LocalDate.class), any(LocalDate.class), any(LocalDate.class), eq("web"));
    }

    /** 明细也要带环境；空白环境归一为空串（只看「未指定」），绝不能当「全部」丢掉。 */
    @Test
    void detail_安装环境透传且空白归一为未指定() {
        when(mapper.selectDetailPage(any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(List.of());

        CapabilityDetailQuery web = detailQuery();
        web.setProfile("web");
        service.detail(web);
        verify(mapper).selectDetailPage(eq("PLUGIN"), isNull(), isNull(),
                any(LocalDate.class), any(LocalDate.class),
                eq("useRatio"), eq("desc"), eq(0), eq(20), eq("web"));

        CapabilityDetailQuery blank = detailQuery();
        blank.setProfile("  ");
        service.detail(blank);
        verify(mapper).selectDetailPage(eq("PLUGIN"), isNull(), isNull(),
                any(LocalDate.class), any(LocalDate.class),
                eq("useRatio"), eq("desc"), eq(0), eq(20), eq(""));
    }

    /** 环境下拉取 6 张事实表 UNION 出的真实值，空串代表「未指定」。 */
    @Test
    void profileOptions_返回真实环境列表且容忍null() {
        when(mapper.selectProfileOptions()).thenReturn(List.of("", "web"));
        assertThat(service.profileOptions()).containsExactly("", "web");

        when(mapper.selectProfileOptions()).thenReturn(null);
        assertThat(service.profileOptions()).isEmpty();
    }

    /** 客户端快照列表：环境过滤与关键字一起精确下推到 count / page 两个查询。 */
    @Test
    void clientSummaries_环境过滤透传() {
        when(mapper.countClientSummaries(any(), any())).thenReturn(1L);
        when(mapper.selectClientSummaries(any(), any(), anyInt(), anyInt())).thenReturn(List.of());

        service.clientSummaries("walls", "web", 1, 20);

        verify(mapper).countClientSummaries(eq("walls"), eq("web"));
        verify(mapper).selectClientSummaries(eq("walls"), eq("web"), eq(0), eq(20));
    }

    private static CapabilityDetailQuery detailQuery() {
        CapabilityDetailQuery q = new CapabilityDetailQuery();
        q.setType("PLUGIN");
        q.setStartTime("2026-09-01");
        q.setEndTime("2026-09-03");
        return q;
    }

    @Test
    void detail_未传排序默认按安装成功率降序() {
        when(mapper.selectDetailPage(any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(List.of());

        service.detail(detailQuery());

        // 明细是目录全量 LEFT JOIN，未安装项一律 0.0%；默认按调用量排序会在调用日志为空时
        // 全部并列、按 id 升序占满首屏，把真正装过的项挤到末页。默认必须是 useRatio DESC。
        verify(mapper).selectDetailPage(eq("PLUGIN"), isNull(), isNull(),
                any(LocalDate.class), any(LocalDate.class),
                eq("useRatio"), eq("desc"), eq(0), eq(20), isNull());
    }

    @Test
    void detail_显式指定排序列仍生效() {
        CapabilityDetailQuery q = detailQuery();
        q.setSortBy("invokeCount");
        q.setSortDir("asc");
        when(mapper.selectDetailPage(any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(List.of());

        service.detail(q);

        verify(mapper).selectDetailPage(eq("PLUGIN"), isNull(), isNull(),
                any(LocalDate.class), any(LocalDate.class),
                eq("invokeCount"), eq("asc"), eq(0), eq(20), isNull());
    }

    @Test
    void detail_使用用户数与名称可作排序列且方向生效() {
        CapabilityDetailQuery q = detailQuery();
        when(mapper.selectDetailPage(any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(List.of());

        q.setSortBy("userCount");
        q.setSortDir("asc");
        service.detail(q);
        verify(mapper).selectDetailPage(eq("PLUGIN"), isNull(), isNull(),
                any(LocalDate.class), any(LocalDate.class),
                eq("userCount"), eq("asc"), eq(0), eq(20), isNull());

        q.setSortBy("name");
        q.setSortDir("desc");
        service.detail(q);
        verify(mapper).selectDetailPage(eq("PLUGIN"), isNull(), isNull(),
                any(LocalDate.class), any(LocalDate.class),
                eq("name"), eq("desc"), eq(0), eq(20), isNull());
    }

    @Test
    void detail_非法排序列与方向回退默认() {
        CapabilityDetailQuery q = detailQuery();
        // 排序列经 Service 白名单 + Mapper 固定分支两道校验，注入串不会进入 SQL
        q.setSortBy("id; DROP TABLE tbl_plugin_info");
        q.setSortDir("DESCENDING");
        when(mapper.selectDetailPage(any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(List.of());

        service.detail(q);

        verify(mapper).selectDetailPage(eq("PLUGIN"), isNull(), isNull(),
                any(LocalDate.class), any(LocalDate.class),
                eq("useRatio"), eq("desc"), eq(0), eq(20), isNull());
    }

    private static CapabilityUsageUpload usageUpload(String clientId, String clientMac) {
        return usageUpload(clientId, clientMac, null);
    }

    private static CapabilityUsageUpload usageUpload(String clientId, String clientMac, String deviceId) {
        CapabilityUsageUpload d = new CapabilityUsageUpload();
        d.setClientId(clientId);
        d.setClientMac(clientMac);
        d.setDeviceId(deviceId);
        d.setClientIp("172.24.224.1");
        d.setProfile("web");
        return d;
    }

    @Test
    void uploadUsage_新设备ID携带MAC时合并历史MAC快照() {
        service.uploadUsage(usageUpload("dev-device-001", "00:15:5D:C1:7E:03"), false);

        verify(mapper).mergeLegacyClientUsage("00:15:5D:C1:7E:03", "dev-device-001",
                "00:15:5D:C1:7E:03", "PLUGIN");
        verify(mapper).deleteLegacyClientUsage("00:15:5D:C1:7E:03", "PLUGIN");
        verify(mapper).mergeLegacyClientUsage("00:15:5D:C1:7E:03", "dev-device-001",
                "00:15:5D:C1:7E:03", "SKILL");
        verify(mapper).deleteLegacyClientUsage("00:15:5D:C1:7E:03", "SKILL");
    }

    @Test
    void uploadUsage_MAC主标识携带deviceId时合并历史设备ID快照() {
        service.uploadUsage(usageUpload("8C:17:59:4C:D7:1D", "8C:17:59:4C:D7:1D",
                "dev-device-001"), false);

        verify(mapper).mergeLegacyClientUsage("dev-device-001", "8C:17:59:4C:D7:1D",
                "8C:17:59:4C:D7:1D", "PLUGIN");
        verify(mapper).deleteLegacyClientUsage("dev-device-001", "PLUGIN");
        verify(mapper).mergeLegacyClientUsage("dev-device-001", "8C:17:59:4C:D7:1D",
                "8C:17:59:4C:D7:1D", "SKILL");
        verify(mapper).deleteLegacyClientUsage("dev-device-001", "SKILL");
    }

    @Test
    void uploadUsage_缺少旧标识时不迁移() {
        service.uploadUsage(usageUpload("dev-device-001", null), false);
        service.uploadUsage(usageUpload("00:15:5D:C1:7E:03", "00:15:5D:C1:7E:03"), false);

        verify(mapper, never()).mergeLegacyClientUsage(any(), any(), any(), any());
        verify(mapper, never()).deleteLegacyClientUsage(any(), any());
    }
}
