package com.dsh.manager.service.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.CapabilityIdentity;
import com.dsh.manager.domain.dto.CapabilityDetailQuery;
import com.dsh.manager.domain.dto.CapabilityFilter;
import com.dsh.manager.domain.dto.CapabilityInstallLogQuery;
import com.dsh.manager.domain.dto.CapabilityInstallUpload;
import com.dsh.manager.domain.dto.CapabilityInvokeUpload;
import com.dsh.manager.domain.dto.CapabilityUsageUpload;
import com.dsh.manager.domain.dto.CapabilityUsageUpload.CapUsageItem;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.*;
import com.dsh.manager.repository.CapabilityMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 能力生态分析（插件 / 技能）服务。
 *
 * <p>所有数据均来自事件日志表（tbl_plugin_ 与 tbl_skill_ 系列表）的真实聚合，
 * 替代前端 dev mock；趋势/环比/分布由查询时计算，不落库派生标记。
 * 插件与技能分别建表（tbl_plugin_info / tbl_skill_info 等），按 type 路由，避免单表数据量过大。
 *
 * <p>日期区间：{@code rangeDays}(7/30/90) 或 {@code startTime/endTime} 二选一；
 * 上一周期取与当前周期等长、紧邻其前的窗口，用于周期环比。
 *
 * <p><b>时间过滤一律用半开区间</b>（{@code >= start AND < end+1天}），
 * 禁止写成 {@code DATE(col) BETWEEN ? AND ?} —— 对索引列套函数会让
 * idx_install_time / idx_invoke_time 彻底失效（实测全表扫描，行数差 90 倍以上）。
 *
 * <p>口径约定（2026-09-07 对齐）：
 * <ul>
 *   <li><b>卸载不参与过滤</b>：「能力数量」「本地安装分布」只看窗口内是否<b>安装成功过</b>，
 *       不排除之后卸载的（能力项, 用户）—— 卸载是安装之后的历史行为，
 *       不影响「本窗口被安装使用过」这一事实；安装/调用次数与成功率同样不因卸载而剔除数据；</li>
 *   <li>「安装次数」= 窗口内全部安装操作（ins_op=1，<b>含失败</b>）；</li>
 *   <li>「调用次数」= 窗口内全部调用事件（<b>含失败</b>，与安装次数口径对称）；</li>
 *   <li>「安装成功率」= 安装成功次数 / 安装操作次数；</li>
 *   <li>「调用成功率」= invoke_status=1 的调用数 / 全部调用数；</li>
 *   <li><b>时间范围内无数据一律补 0</b>：成功率无记录为 0.0（不再返回 null），
 *       趋势按日补零，两期都为 0 的环比为 0.0 而非「新增」；</li>
 *   <li>各卡环比为「相对上周期的变化率」，但<b>成功率类一律用百分点差</b>
 *       （避免 94%→95% 被读成 +1%），且「较上周 / 较上月 / 自定义区间」三种周期口径一致。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class CapabilityService {

    private final CapabilityMapper mapper;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE; // yyyy-MM-dd
    private static final DateTimeFormatter MM_DD = DateTimeFormatter.ofPattern("MM-dd");

    /** 业务时区固定为北京时间，不依赖 JVM 默认时区（容器常为 UTC，会导致"今天"差 8 小时）。 */
    private static final ZoneId BIZ_ZONE = ZoneId.of("Asia/Shanghai");

    /** 无数据补零用的 0.0 常量（成功率类指标时间范围内无记录时的展示值）。 */
    private static final Double ZERO = Double.valueOf(0.0);

    // ---------------------------------------------------------------------
    // 公共辅助
    // ---------------------------------------------------------------------

    /** 规范化类型：非 SKILL 一律视为 PLUGIN（缺省 PLUGIN）。 */
    private String normalizeType(String type) {
        return "SKILL".equalsIgnoreCase(type) ? "SKILL" : "PLUGIN";
    }

    /**
     * 安装环境过滤参数规范化。
     * <p>null / 未传 = 全部环境（默认，SQL 与改造前逐字等价）；
     * 空串 = 只看「未指定」（旧客户端 / 未带环境的埋点落库为 ''）；
     * 其它值 trim 后精确匹配 dsh Profile 名。profile 列 NOT NULL，不需要 IS NULL 兜底。
     */
    private static String filterProfile(String raw) {
        return raw == null ? null : raw.trim();
    }

    /**
     * 解析日期区间为「当前周期 + 上一周期（等长、紧邻）」。
     *
     * <p>对外暴露三个边界：{@code prevStart} / {@code start} / {@code endPlus1}，
     * 当前周期 = [start, endPlus1)，上一周期 = [prevStart, start)；
     * 两者拼接正好是 [prevStart, endPlus1)，一条 SQL 一次索引范围扫描即可同时算出 cur 与 prev。
     *
     * <p>另保留 {@code end}（含尾日）用于趋势图按日补零。
     */
    private Range resolveRange(CapabilityFilter f) {
        LocalDate start;
        LocalDate end;
        if (f.getStartTime() != null && !f.getStartTime().isBlank()
                && f.getEndTime() != null && !f.getEndTime().isBlank()) {
            start = parseDate(f.getStartTime());
            end = parseDate(f.getEndTime());
        } else {
            int days = (f.getRangeDays() != null
                    && (f.getRangeDays() == 7 || f.getRangeDays() == 30 || f.getRangeDays() == 90))
                    ? f.getRangeDays() : 7;
            end = LocalDate.now(BIZ_ZONE);
            start = end.minusDays(days - 1L);
        }
        if (start.isAfter(end)) {
            // 前端误传倒置区间时交换，避免 BETWEEN 恒空导致整页归零
            LocalDate tmp = start;
            start = end;
            end = tmp;
        }
        long len = ChronoUnit.DAYS.between(start, end) + 1;
        LocalDate prevEnd = start.minusDays(1);
        LocalDate prevStart = prevEnd.minusDays(len - 1);
        return new Range(start, end, end.plusDays(1), prevStart, prevEnd);
    }

    private LocalDate parseDate(String s) {
        String t = s.trim();
        if (t.length() >= 10) {
            t = t.substring(0, 10); // 兼容 yyyy-MM-dd / yyyy-MM-ddTHH:mm:ss / yyyy-MM-dd HH:mm:ss
        }
        return LocalDate.parse(t, DATE_FMT);
    }

    /**
     * 环比百分比（cur 相对 prev 的增长率，保留 1 位小数）。
     *
     * <p>两期<b>都为 0</b>（时间范围内完全没有数据）时返回 {@code 0.0} —— 语义是"持平"，
     * 早期版本一律返回 null 会把「上期 0、本期 0」显示成「新增」，与直觉相反。
     *
     * <p>仅 {@code prev <= 0 且 cur > 0} 返回 {@code null}（上期无数据、本期有，属真"新增"，
     * 无法计算增长率），由前端显示「新增」。
     */
    private static Double pct(double cur, double prev) {
        if (prev <= 0) {
            return cur <= 0 ? Double.valueOf(0.0) : null;
        }
        return round1((cur - prev) / prev * 100.0);
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /**
     * 百分点差（两个百分比相减）：90.0% → 95.0% 记为 +5.0，用于成功率这类本身就是百分比的指标。
     *
     * <p>与 {@link #pct} 保持同一套边界语义：两期都无数据为 0.0（持平）；
     * 只有一期有数据时无法比较，返回 null 由前端显示「新增」。
     * 无论周期是近 7 日（较上周）、近 30 日（较上月）还是自定义区间，成功率环比一律走这里，
     * 绝不能用相对增长率（94%→95% 会被读成 +1%）。
     */
    private static Double deltaPoint(Double cur, Double prev) {
        if (cur == null && prev == null) {
            return Double.valueOf(0.0);
        }
        if (cur == null || prev == null) {
            return null;
        }
        return round1(cur - prev);
    }

    /**
     * 每日聚合 → 趋势点（withInstallGrowth 时计算日环比增长率）。
     *
     * <p>入参必须是已按日补零的完整序列，否则"日环比"会退化成"相对上一个有数据的日子"。
     */
    private List<TrendItemVO> toTrendItems(List<CapabilityDailyAggVO> aggs, boolean withInstallGrowth) {
        List<TrendItemVO> items = new ArrayList<>();
        Long prevInstall = null;
        for (CapabilityDailyAggVO a : aggs) {
            TrendItemVO t = new TrendItemVO();
            t.setDate(a.getStatDate().format(DATE_FMT));
            t.setInstallCount(toInt(a.getInstallCount()));
            t.setInvokeCount(toInt(a.getInvokeCount()));
            t.setUserCount(a.getUserCount());
            if (withInstallGrowth) {
                // 注意：不能写成 `prevInstall == null ? 0.0 : pct(...)` —— 三元两侧一个是
                // double 一个是 Double，Java 会做二进制数值提升把 pct 的结果拆箱，返回 null 时直接 NPE。
                Double growth;
                if (prevInstall == null) {
                    growth = Double.valueOf(0.0);
                } else {
                    growth = pct(a.getInstallCount(), prevInstall);
                }
                t.setInstallGrowth(growth);
                prevInstall = a.getInstallCount();
            }
            items.add(t);
        }
        return items;
    }

    private static int toInt(long v) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, v));
    }

    private record Range(LocalDate start, LocalDate end, LocalDate endPlus1,
                         LocalDate prevStart, LocalDate prevEnd) {
    }

    // ---------------------------------------------------------------------
    // 业务方法
    // ---------------------------------------------------------------------

    /** 核心指标卡（4 块 + 四项环比）。 */
    public CapabilityOverviewVO overview(CapabilityFilter f) {
        String type = normalizeType(f.getType());
        Range r = resolveRange(f);
        String profile = filterProfile(f.getProfile());

        CapabilityOverviewVO vo = new CapabilityOverviewVO();
        vo.setType(type);

        // ① 能力数量 = 窗口内「安装过」的能力项数（存在用户安装成功，不排除之后卸载）
        CapabilityInstalledAggVO eff = mapper.installedItemCountRange(
                type, f.getTenantId(), f.getName(), r.prevStart, r.start, r.endPlus1, profile);
        vo.setCount((int) eff.getInstalledCur());
        vo.setWeekRatio(pct(eff.getInstalledCur(), eff.getInstalledPrev()));

        // ② 安装次数（ins_op=1，含失败）
        CapabilityPeriodAggVO inst = mapper.sumInstallRange(
                type, f.getTenantId(), r.prevStart, r.start, r.endPlus1, profile);
        vo.setInstallCount(inst.getInstallCur());
        vo.setInstallWeekRatio(pct(inst.getInstallCur(), inst.getInstallPrev()));

        // ③ 调用次数（全部调用，含失败，与安装次数口径对称）
        CapabilityPeriodAggVO inv = mapper.sumInvokeRange(
                type, f.getTenantId(), r.prevStart, r.start, r.endPlus1, profile);
        vo.setInvokeCount(inv.getInvokeCur());
        vo.setInvokeWeekRatio(pct(inv.getInvokeCur(), inv.getInvokePrev()));

        // ④ 安装成功率 + 百分点差。SQL 在无安装记录时返回 NULL，此处统一补 0.0：
        // 前端要求「时间范围内没有数据显示 0」，不能显示 '-'。
        CapabilityUseRatioAggVO ur = mapper.installSuccessRatioRange(
                type, f.getTenantId(), r.prevStart, r.start, r.endPlus1, profile);
        Double curRatio = ur != null ? ur.getCur() : null;
        Double prevRatio = ur != null ? ur.getPrev() : null;
        vo.setUseRatio(curRatio == null ? ZERO : curRatio);
        vo.setUseRatioWeekRatio(deltaPoint(curRatio, prevRatio));
        return vo;
    }

    /** 使用热度 TOP10（按 metric 降序）。 */
    public TopResultVO top(CapabilityFilter f, String metric) {
        String type = normalizeType(f.getType());
        String m = "userCount".equals(metric) ? "userCount" : "invokeCount";
        Range range = resolveRange(f);
        String profile = filterProfile(f.getProfile());
        List<TopItemVO> rows = mapper.selectTop(type, f.getTenantId(), f.getName(), m, 10,
                range.start, range.endPlus1, profile);
        int rank = 1;
        for (TopItemVO r : rows) {
            r.setRank(rank++);
        }
        TopResultVO vo = new TopResultVO();
        vo.setMetric(m);
        vo.setItems(rows);
        return vo;
    }

    /** 安装趋势（柱 数量 + 折线 增长率）。 */
    public InstallTrendResultVO installTrend(CapabilityFilter f, String metric) {
        String type = normalizeType(f.getType());
        Range r = resolveRange(f);
        List<CapabilityDailyAggVO> aggs = dailyTrend(type, f.getTenantId(), filterProfile(f.getProfile()), r);
        InstallTrendResultVO vo = new InstallTrendResultVO();
        // 前端默认 metric=installGrowth（见 capability.ts getCapabilityInstallTrend），仅显式传入 installCount 才切换
        vo.setMetric("installCount".equals(metric) ? "installCount" : "installGrowth");
        vo.setItems(toTrendItems(aggs, true));
        return vo;
    }

    /** 使用趋势（双 Y 轴折线：调用次数 + 使用用户数）。 */
    public InvokeTrendResultVO invokeTrend(CapabilityFilter f) {
        String type = normalizeType(f.getType());
        Range r = resolveRange(f);
        InvokeTrendResultVO vo = new InvokeTrendResultVO();
        vo.setItems(toTrendItems(dailyTrend(type, f.getTenantId(), filterProfile(f.getProfile()), r), false));
        return vo;
    }

    /**
     * 取每日聚合，并<b>按日补零</b>。
     *
     * <p>SQL 只会返回有事件的日期；不补零会导致：① 图表点位凭空缺失，看起来像数据断更；
     * ② 日环比的分母变成"上一个有数据的日子"，跨了好几天仍标称"日环比"。
     */
    private List<CapabilityDailyAggVO> dailyTrend(String type, String tenantId, String profile, Range r) {
        List<CapabilityDailyAggVO> aggs = mapper.selectDailyTrend(type, tenantId, r.start, r.endPlus1, profile);
        Map<LocalDate, CapabilityDailyAggVO> byDate = new LinkedHashMap<>();
        for (CapabilityDailyAggVO a : aggs) {
            if (a.getStatDate() != null) {
                byDate.put(a.getStatDate(), a);
            }
        }
        List<CapabilityDailyAggVO> filled = new ArrayList<>();
        for (LocalDate d = r.start; !d.isAfter(r.end); d = d.plusDays(1)) {
            CapabilityDailyAggVO a = byDate.get(d);
            if (a == null) {
                a = new CapabilityDailyAggVO();
                a.setStatDate(d);
            }
            filled.add(a);
        }
        return filled;
    }

    /** 本地安装分布（INSTALL_DIST 区间 / INSTALL_TREND 按日）。 */
    public DistributionResultVO distribution(CapabilityFilter f, String metric) {
        String type = normalizeType(f.getType());
        String profile = filterProfile(f.getProfile());
        DistributionResultVO vo = new DistributionResultVO();
        if ("INSTALL_TREND".equals(metric)) {
            vo.setMetric("INSTALL_TREND");
            Range r = resolveRange(f);
            List<CapabilityDailyAggVO> aggs = dailyTrend(type, f.getTenantId(), profile, r);
            List<DistributionBucketVO> buckets = new ArrayList<>();
            for (CapabilityDailyAggVO a : aggs) {
                DistributionBucketVO b = new DistributionBucketVO();
                b.setLabel(a.getStatDate().format(MM_DD));
                // 注意：此处用 installUserCount（安装成功去重用户数），不是 userCount（调用去重用户数）
                // 早期版本错用了 userCount，导致「安装趋势」图里画的其实是调用用户数。
                b.setUserCount(a.getInstallUserCount());
                b.setInstallCount(toInt(a.getInstallCount()));
                buckets.add(b);
            }
            vo.setBuckets(buckets);
        } else {
            vo.setMetric("INSTALL_DIST");
            Range r = resolveRange(f);
            // 与 INSTALL_TREND 保持同一套筛选：租户 + 名称都要传，否则两个模式数字对不上
            vo.setBuckets(mapper.selectInstallDist(type, f.getTenantId(), f.getName(),
                    r.start, r.endPlus1, profile));
        }
        return vo;
    }

    /** 明细分页允许排序的列，与 CapabilityMapper.selectDetailPage 的 when 分支一一对应。
     *  列名经白名单校验后传给 Mapper，Mapper 再用固定分支生成 ORDER BY，用户输入不进 SQL。
     *  新增可排序列必须同时改这里、Mapper 和前端下拉。 */
    private static final Set<String> DETAIL_SORT_COLUMNS =
            Set.of("invokeCount", "userCount", "useRatio", "invokeSuccessRatio", "name");

    /** 明细页（分页 + 排序 + 时间窗口）。 */
    public PageResult<CapabilityDetailRowVO> detail(CapabilityDetailQuery q) {
        q.validate();
        String type = normalizeType(q.getType());
        String profile = filterProfile(q.getProfile());
        // 默认按「安装成功率」降序。明细是目录全量 LEFT JOIN，窗口内没有安装/调用记录的
        // 能力项一律显示 0.0%；若默认按调用量排序，在调用日志为空（或全为 0）时所有行
        // 并列，次级按目录 id 升序会把演示/未安装项排满首屏，真正装过的少数项被挤到末页，
        // 用户看到的全是 0.0%，误以为「一个都没安装」。用户可自选其它列与升降序。
        String sortBy = q.getSortBy() != null && DETAIL_SORT_COLUMNS.contains(q.getSortBy())
                ? q.getSortBy() : "useRatio";
        String sortDir = "asc".equalsIgnoreCase(q.getSortDir()) ? "asc" : "desc";
        int page = q.page();
        int size = q.size();
        int offset = (page - 1) * size;
        // 时间窗口统一由 resolveRange 解析：支持 startTime/endTime 与 rangeDays 两种写法
        Range r = resolveRange(q);
        List<CapabilityDetailRowVO> list =
                mapper.selectDetailPage(type, q.getTenantId(), q.getName(), r.start, r.endPlus1,
                        sortBy, sortDir, offset, size, profile);
        long total = mapper.countDetail(type, q.getTenantId(), q.getName());
        return new PageResult<>(list, total, page, size);
    }

    /**
     * 单条能力项明细（含每日趋势）。未命中返回 null，由 Controller 转 1001。
     */
    public CapabilityDetailInfoVO detailByName(CapabilityFilter f) {
        String type = normalizeType(f.getType());
        Range r = resolveRange(f);
        String profile = filterProfile(f.getProfile());
        CapabilityItemBaseVO base = mapper.selectItemByName(type, f.getTenantId(), f.getName(),
                f.getCapCode(), r.start, r.endPlus1, profile);
        if (base == null) {
            return null;
        }
        List<CapabilityDailyAggVO> aggs = fillItemDaily(
                mapper.selectItemDaily(base.getId(), type, r.start, r.endPlus1, profile), r);

        CapabilityDetailInfoVO info = new CapabilityDetailInfoVO();
        info.setCapCode(base.getCapCode());
        info.setName(base.getName());
        info.setType(base.getType());
        info.setInvokeCount(base.getInvokeCount());
        info.setUserCount(base.getUserCount());
        info.setUseRatio(base.getUseRatio());
        info.setInvokeSuccessRatio(base.getInvokeSuccessRatio());
        info.setDescription(base.getDescription());
        info.setRecentActiveTime(base.getRecentActiveTime());
        info.setDaily(toTrendItems(aggs, false));
        return info;
    }

    /** 单条能力项的每日趋势同样按日补零。 */
    private List<CapabilityDailyAggVO> fillItemDaily(List<CapabilityDailyAggVO> aggs, Range r) {
        Map<LocalDate, CapabilityDailyAggVO> byDate = new LinkedHashMap<>();
        for (CapabilityDailyAggVO a : aggs) {
            if (a.getStatDate() != null) {
                byDate.put(a.getStatDate(), a);
            }
        }
        List<CapabilityDailyAggVO> filled = new ArrayList<>();
        for (LocalDate d = r.start; !d.isAfter(r.end); d = d.plusDays(1)) {
            CapabilityDailyAggVO a = byDate.get(d);
            if (a == null) {
                a = new CapabilityDailyAggVO();
                a.setStatDate(d);
            }
            filled.add(a);
        }
        return filled;
    }

    /**
     * 租户下拉选项（首项固定为「全部租户」，其余为日志表中真实出现过的 tenant_id）。
     *
     * <p>早期版本写死返回 {@code t_001/示例租户A}、{@code t_002/示例租户B}，下拉显示的是假数据；
     * 现改为从 plugin/skill 四张事件日志表真实 distinct 查询（见 {@code CapabilityMapper.selectTenantOptions}）。
     * 数据库没有独立的租户名表，故 id 与 name 均用 tenant_id 原值。
     */
    public CapabilityTenantResultVO tenants() {
        List<CapabilityTenantVO> list = new ArrayList<>();
        list.add(buildTenant("", "全部租户"));
        List<String> ids = mapper.selectTenantOptions();
        if (ids != null) {
            for (String id : ids) {
                if (id != null && !id.isBlank()) {
                    list.add(buildTenant(id, id));
                }
            }
        }
        CapabilityTenantResultVO vo = new CapabilityTenantResultVO();
        vo.setList(list);
        return vo;
    }

    /**
     * 「安装环境」下拉选项：6 张事实表里真实出现过的 dsh Profile（含空串「未指定」）。
     * 前端在此基础上自行补首项「全部」（不传 profile），默认保持现状统计口径。
     */
    public List<String> profileOptions() {
        List<String> values = mapper.selectProfileOptions();
        return values == null ? List.of() : values;
    }

    private static CapabilityTenantVO buildTenant(String id, String name) {
        CapabilityTenantVO t = new CapabilityTenantVO();
        t.setId(id);
        t.setName(name);
        return t;
    }

    /**
     * 归一化「本地安装」上报。
     *
     * <p>客户端把本地装的东西作为新类型上报（LOCAL_PLUGIN / LOCAL_SKILL），
     * 管控端仍按插件/技能分表落库，另外把来源标成 LOCAL：
     * 这样看板既能沿用既有的插件/技能维度，又能单独筛本地来源，
     * 且「A 上传→B 下载后本地安装」的埋点来源仍是 LOCAL，与用户口径一致。
     */
    private static void normalizeLocalSource(String rawKind,
                                             java.util.function.Consumer<String> kindSink,
                                             java.util.function.Consumer<String> sourceSink) {
        if (rawKind == null) {
            return;
        }
        String kind = rawKind.trim().toUpperCase(java.util.Locale.ROOT);
        if (!kind.startsWith("LOCAL_")) {
            return;
        }
        sourceSink.accept("LOCAL");
        kindSink.accept(kind.contains("SKILL") ? "SKILL" : "PLUGIN");
    }

    // ===================== 客户端上传接口（安装/调用/在用快照） =====================

    /** 上传安装/卸载事件。 */
    public ApiResult<Void> uploadInstall(CapabilityInstallUpload d) {
        String err = validateClient(d.getClientId(), d.getClientIp());
        if (err != null) {
            return ApiResult.fail(1002, err);
        }
        // capCode 允许为空：按归类规则用 capName 兜底；两者都空则无法归类，直接拒绝
        String code = CapabilityIdentity.resolveCode(d.getCapCode(), d.getCapName());
        if (code == null) {
            return ApiResult.fail(1002, "capCode 与 capName 不能同时为空");
        }
        d.setCapCode(code);
        normalizeLocalSource(d.getCapKind(), d::setCapKind, d::setCapSource);
        ensureCapability(code, d.getCapName(), d.getCapKind(), d.getCapVersion());
        mapper.insertInstallLog(d);
        return ApiResult.success();
    }

    /** 上传调用事件。 */
    public ApiResult<Void> uploadInvoke(CapabilityInvokeUpload d) {
        String err = validateClient(d.getClientId(), d.getClientIp());
        if (err != null) {
            return ApiResult.fail(1002, err);
        }
        // capCode 允许为空：按归类规则用 capName 兜底；两者都空则无法归类，直接拒绝
        String code = CapabilityIdentity.resolveCode(d.getCapCode(), d.getCapName());
        if (code == null) {
            return ApiResult.fail(1002, "capCode 与 capName 不能同时为空");
        }
        d.setCapCode(code);
        normalizeLocalSource(d.getCapKind(), d::setCapKind, d::setCapSource);
        ensureCapability(code, d.getCapName(), d.getCapKind(), d.getCapVersion());
        mapper.insertInvokeLog(d);
        return ApiResult.success();
    }

    /**
     * 上传客户端当前「在用 / 调用」快照。
     *
     * <p>按 capKind 把清单拆分为插件/技能两组，分别 upsert 与重置对应分表
     * （tbl_plugin_client_usage / tbl_skill_client_usage），保证快照精确。
     *
     * @param called true=调用快照(upload/called)，false=在用快照(upload/used)
     */
    public ApiResult<Void> uploadUsage(CapabilityUsageUpload d, boolean called) {
        String err = validateClient(d.getClientId(), d.getClientIp());
        if (err != null) {
            return ApiResult.fail(1002, err);
        }
        String flag = called ? "called" : "used";
        // 环境（dsh Profile 名）是快照的唯一维度之一：写入与「清单外归零」必须用同一个值，
        // 否则切换 Profile 上报会把另一环境的在用状态误清。老客户端不传时归为空串。
        String profile = nullToEmpty(d.getProfile());
        d.setProfile(profile);
        // clientId 口径在 MAC / dev- 设备 ID 之间切换过，首次带旧标识上报时合并快照，
        // 否则同一台机器会在管控端同时出现「旧 clientId」和「新 clientId」两行。
        migrateLegacyClientIfNeeded(d);
        List<String> pluginCodes = new ArrayList<>();
        List<String> skillCodes = new ArrayList<>();
        if (d.getItems() != null) {
            for (CapUsageItem it : d.getItems()) {
                // 能力项必须有版本：无版本视为无效数据，不写目录也不写快照，
                // 避免 tbl_*_client_usage 出现 cap_version 为空/空白的脏行。
                String version = trimToNull(it.getCapVersion());
                if (version == null) {
                    continue;
                }
                // capCode 允许为空：按归类规则用 capName 兜底；两者都空则跳过该项
                String code = CapabilityIdentity.resolveCode(it.getCapCode(), it.getCapName());
                if (code == null) {
                    continue;
                }
                normalizeLocalSource(it.getCapKind(), it::setCapKind, it::setCapSource);
                ensureCapability(code, it.getCapName(), it.getCapKind(), version);
                mapper.upsertClientUsage(d, code, it.getCapKind(), flag, version);
                if ("SKILL".equalsIgnoreCase(it.getCapKind())) {
                    skillCodes.add(code);
                } else {
                    pluginCodes.add(code);
                }
            }
        }
        // 清单外的该客户端能力：对应 flag 归零（清单内已由 upsert 置 1）。
        // 快照代表「该客户端 + 该环境」当前完整集合，插件/技能两表各自独立重置。
        mapper.resetClientUsageFlag(d.getClientId(), profile, pluginCodes.isEmpty() ? null : pluginCodes, flag, "PLUGIN");
        mapper.resetClientUsageFlag(d.getClientId(), profile, skillCodes.isEmpty() ? null : skillCodes, flag, "SKILL");
        return ApiResult.success();
    }

    /**
     * 查询某客户端当前在用 / 调用快照，回答「当前客户端正在使用哪些插件 / 技能」。
     *
     * <p>数据来自 {@code tbl_plugin_client_usage} / {@code tbl_skill_client_usage}，
     * 由直传上传（/upload/used、/upload/called）与埋点消费（安装/卸载/调用事件）共同维护。
     *
     * @param profile  dsh 环境（Profile 名）；null=不过滤环境（兼容旧调用），空串=只看「未指定」
     * @param onlyUsed true=仅返回当前在使用(is_used=1)；false=返回全部快照行（含仅调用过）
     */
    public ApiResult<List<ClientUsageItemVO>> clientUsage(String clientId, String profile, boolean onlyUsed) {
        if (clientId == null || clientId.isBlank()) {
            return ApiResult.fail(1002, "clientId 必填");
        }
        String p = profile == null ? null : profile.trim();
        List<ClientUsageItemVO> list = mapper.selectClientUsage(clientId, p, onlyUsed);
        return ApiResult.success(list);
    }

    /**
     * 管控端「客户端快照」列表：上报过快照的客户端，按最近活跃倒序分页。
     *
     * <p>按 client_id + profile 聚合插件/技能两张快照表，管理端低频读接口；
     * keyword 对 clientId / clientIp / profile 做包含匹配，size 上限 200 防止一次拉全表。
     */
    public ApiResult<PageResult<ClientSummaryVO>> clientSummaries(String keyword, String profile, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.min(Math.max(1, size), 200);
        String kw = keyword == null ? "" : keyword.trim();
        String pf = filterProfile(profile);
        long total = mapper.countClientSummaries(kw, pf);
        List<ClientSummaryVO> list = mapper.selectClientSummaries(kw, pf, (p - 1) * s, s);
        return ApiResult.success(new PageResult<>(list, total, p, s));
    }

    /**
     * 安装记录流水（分页）。
     *
     * <p>与明细页口径的关键差异：<b>type 允许为空</b>，空表示插件 + 技能合并按时间倒序，
     * 因为安装记录是流水（「这台机器刚才装了什么、从哪个仓库装、花了多久」），
     * 用户不该被迫先选类型才能看到。
     *
     * <p>时间窗口沿用 resolveRange（默认最近 7 天），过滤落在 install_time 上，
     * 是客户端上报的<b>真实操作时间</b>；补报场景下入库时间可能晚于它。
     */
    public PageResult<CapabilityInstallLogVO> installLogs(CapabilityInstallLogQuery q) {
        q.validate();
        String rawType = q.getType() == null ? "" : q.getType().trim();
        String type = rawType.isEmpty() ? null : ("SKILL".equalsIgnoreCase(rawType) ? "SKILL" : "PLUGIN");
        String profile = filterProfile(q.getProfile());
        String keyword = q.getKeyword() == null ? "" : q.getKeyword().trim();
        Range r = resolveRange(q);
        int page = q.page();
        int size = q.size();
        long total = mapper.countInstallLogs(q.getTenantId(), type, keyword, q.getAction(),
                profile, r.start, r.endPlus1);
        List<CapabilityInstallLogVO> list = total == 0 ? List.of()
                : mapper.selectInstallLogs(q.getTenantId(), type, keyword, q.getAction(),
                profile, r.start, r.endPlus1, (page - 1) * size, size);
        return new PageResult<>(list, total, page, size);
    }

    /** 版本号空白视为缺失（能力项不允许无版本）。 */
    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String v = value.trim();
        return v.isEmpty() ? null : v;
    }

    /** 环境名空白视为空串「未指定」；profile 列 NOT NULL，且唯一键不能出现 NULL。 */
    private static String nullToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 合并历史 clientId 到当前 clientId。
     *
     * <p>两种方向都支持，且都要求「旧标识由客户端显式给出」，避免按 IP / 用户猜：
     * <ol>
     *   <li>clientId 是 dev- 设备 ID、clientMac 是标准 MAC：合并历史 MAC → 设备 ID
     *       （短暂切到设备 ID 的那批客户端）；</li>
     *   <li>clientId 是标准 MAC、deviceId 是 dev- 设备 ID：合并历史设备 ID → MAC
     *       （改回物理 MAC 后的当前口径）。</li>
     * </ol>
     * 两个标识都不带时绝不迁移，旧客户端行为完全不变。
     */
    private void migrateLegacyClientIfNeeded(CapabilityUsageUpload d) {
        String current = trimToNull(d.getClientId());
        String mac = trimToNull(d.getClientMac());
        String deviceId = trimToNull(d.getDeviceId());
        if (current == null) {
            return;
        }
        String legacy;
        if (!looksLikeMac(current) && looksLikeMac(mac) && !current.equalsIgnoreCase(mac)) {
            legacy = mac;
        } else if (looksLikeMac(current) && deviceId != null
                && deviceId.startsWith("dev-") && !deviceId.equalsIgnoreCase(current)) {
            legacy = deviceId;
        } else {
            return;
        }
        String newMac = looksLikeMac(current) ? current : mac;
        mapper.mergeLegacyClientUsage(legacy, current, newMac, "PLUGIN");
        mapper.deleteLegacyClientUsage(legacy, "PLUGIN");
        mapper.mergeLegacyClientUsage(legacy, current, newMac, "SKILL");
        mapper.deleteLegacyClientUsage(legacy, "SKILL");
    }

    /** 标准冒号分隔 6 段 MAC（不区分大小写）；只有这种历史值才允许被迁移。 */
    private static boolean looksLikeMac(String value) {
        if (value == null || value.length() != 17) {
            return false;
        }
        for (int i = 0; i < 17; i++) {
            char c = value.charAt(i);
            if (i % 3 == 2) {
                if (c != ':') return false;
            } else if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) {
                return false;
            }
        }
        return true;
    }

    private String validateClient(String clientId, String clientIp) {
        if (clientId == null || clientId.isBlank()) {
            return "clientId 必填";
        }
        if (clientIp == null || clientIp.isBlank()) {
            return "clientIp 必填";
        }
        return null;
    }

    /**
     * 目录自动注册（不存在则插入，存在则更新名称/版本/类型）。
     *
     * <p>{@code capCode} 允许为空：按 {@link CapabilityIdentity} 归类规则用 {@code capName} 兜底，
     * 两者都空则跳过（该条无法归类）。
     */
    private void ensureCapability(String capCode, String capName, String capKind, String capVersion) {
        String code = CapabilityIdentity.resolveCode(capCode, capName);
        if (code == null) {
            return;
        }
        mapper.upsertCapabilityInfo(code, capName, capKind, capVersion);
    }
}
