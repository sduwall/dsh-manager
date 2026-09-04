package com.dsh.manager.service.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.CapabilityIdentity;
import com.dsh.manager.domain.dto.CapabilityDetailQuery;
import com.dsh.manager.domain.dto.CapabilityFilter;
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
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 能力生态分析（插件 / 技能）服务。
 *
 * <p>所有数据均来自事件日志表（tbl_plugin_ 与 tbl_skill_ 系列表）的真实聚合，
 * 替代前端 dev mock；趋势/环比/分布由查询时计算，不落库派生标记。
 * 插件与技能分别建表（tbl_plugin_info / tbl_skill_info 等），按 type 路由，避免单表数据量过大。
 *
 * <p>日期区间：{@code rangeDays}(7/30/90) 或 {@code startTime/endTime} 二选一；
 * 上一周期取与当前周期等长、紧邻其前的窗口，用于周/期环比。
 *
 * <p>数据来源统一为这几张日志表：客户端上传接口直接写入，埋点链路则由
 * {@code CapabilityTrackConsumer} 解析 tbl_track_events 后写回同样的表，
 * 不额外建预聚合展示表。
 */
@Service
@RequiredArgsConstructor
public class CapabilityService {

    private final CapabilityMapper mapper;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE; // yyyy-MM-dd
    private static final DateTimeFormatter MM_DD = DateTimeFormatter.ofPattern("MM-dd");

    // ---------------------------------------------------------------------
    // 公共辅助
    // ---------------------------------------------------------------------

    /** 规范化类型：非 SKILL 一律视为 PLUGIN（缺省 PLUGIN）。 */
    private String normalizeType(String type) {
        return "SKILL".equalsIgnoreCase(type) ? "SKILL" : "PLUGIN";
    }

    /** 解析日期区间为「当前周期 + 上一周期（等长、紧邻）」。 */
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
            end = LocalDate.now();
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
        return new Range(start, end, prevStart, prevEnd);
    }

    private LocalDate parseDate(String s) {
        String t = s.trim();
        if (t.length() >= 10) {
            t = t.substring(0, 10); // 兼容 yyyy-MM-dd / yyyy-MM-ddTHH:mm:ss / yyyy-MM-dd HH:mm:ss
        }
        return LocalDate.parse(t, DATE_FMT);
    }

    /** 环比百分比（cur 相对 prev 的增长率，保留 1 位小数）。 */
    private static double pct(double cur, double prev) {
        if (prev <= 0) {
            return 0.0;
        }
        return round1((cur - prev) / prev * 100.0);
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /** 每日聚合 → 趋势点（withInstallGrowth 时计算日环比增长率）。 */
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
                t.setInstallGrowth(prevInstall == null ? 0.0 : pct(a.getInstallCount(), prevInstall));
                prevInstall = a.getInstallCount();
            }
            items.add(t);
        }
        return items;
    }

    private static int toInt(long v) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, v));
    }

    private record Range(LocalDate start, LocalDate end, LocalDate prevStart, LocalDate prevEnd) {
    }

    // ---------------------------------------------------------------------
    // 业务方法
    // ---------------------------------------------------------------------

    /** 核心指标卡（4 块 + 四项环比）。 */
    public CapabilityOverviewVO overview(CapabilityFilter f) {
        String type = normalizeType(f.getType());
        Range r = resolveRange(f);

        CapabilityOverviewVO vo = new CapabilityOverviewVO();
        vo.setType(type);
        vo.setCount(mapper.countItems(type, f.getTenantId()));

        CapabilityPeriodAggVO period =
                mapper.sumDailyRange(type, f.getTenantId(), r.start, r.end, r.prevStart, r.prevEnd);
        vo.setInstallCount(period.getInstallCur());
        vo.setInvokeCount(period.getInvokeCur());

        CapabilityUseRatioAggVO ur =
                mapper.weightedUseRatioRange(type, f.getTenantId(), r.start, r.end, r.prevStart, r.prevEnd);
        double useRatioCur = Objects.nonNull(ur) && ur.getCur() != null ? round1(ur.getCur()) : 0.0;
        double useRatioPrev = Objects.nonNull(ur) && ur.getPrev() != null ? ur.getPrev() : 0.0;
        vo.setUseRatio(useRatioCur);

        CapabilityActiveAggVO active =
                mapper.activeCountRange(type, f.getTenantId(), r.start, r.end, r.prevStart, r.prevEnd);
        vo.setWeekRatio(pct(active.getActiveCur(), active.getActivePrev()));
        vo.setInstallWeekRatio(pct(period.getInstallCur(), period.getInstallPrev()));
        vo.setInvokeWeekRatio(pct(period.getInvokeCur(), period.getInvokePrev()));
        vo.setUseRatioWeekRatio(pct(useRatioCur, useRatioPrev));
        return vo;
    }

    /** 使用热度 TOP10（按 metric 降序）。 */
    public TopResultVO top(CapabilityFilter f, String metric) {
        String type = normalizeType(f.getType());
        String m = "userCount".equals(metric) ? "userCount" : "invokeCount";
        Range range = resolveRange(f);
        List<TopItemVO> rows = mapper.selectTop(type, f.getTenantId(), f.getName(), m, 10, range.start, range.end);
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
        List<CapabilityDailyAggVO> aggs = dailyTrend(type, f.getTenantId(), r);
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
        vo.setItems(toTrendItems(dailyTrend(type, f.getTenantId(), r), false));
        return vo;
    }

    /** 取每日聚合。 */
    private List<CapabilityDailyAggVO> dailyTrend(String type, String tenantId, Range r) {
        return mapper.selectDailyTrend(type, tenantId, r.start, r.end);
    }

    /** 本地安装分布（INSTALL_DIST 区间 / INSTALL_TREND 按日）。 */
    public DistributionResultVO distribution(CapabilityFilter f, String metric) {
        String type = normalizeType(f.getType());
        DistributionResultVO vo = new DistributionResultVO();
        if ("INSTALL_TREND".equals(metric)) {
            vo.setMetric("INSTALL_TREND");
            Range r = resolveRange(f);
            List<CapabilityDailyAggVO> aggs = dailyTrend(type, f.getTenantId(), r);
            List<DistributionBucketVO> buckets = new ArrayList<>();
            for (CapabilityDailyAggVO a : aggs) {
                DistributionBucketVO b = new DistributionBucketVO();
                b.setLabel(a.getStatDate().format(MM_DD));
                b.setUserCount(a.getUserCount());
                b.setInstallCount(toInt(a.getInstallCount()));
                buckets.add(b);
            }
            vo.setBuckets(buckets);
        } else {
            vo.setMetric("INSTALL_DIST");
            Range r = resolveRange(f);
            vo.setBuckets(mapper.selectInstallDist(type, r.start, r.end));
        }
        return vo;
    }

    /** 明细页（分页 + 排序 + 时间窗口）。 */
    public PageResult<CapabilityDetailRowVO> detail(CapabilityDetailQuery q) {
        q.validate();
        String type = normalizeType(q.getType());
        String sortBy = "useRatio".equals(q.getSortBy()) ? "useRatio" : "invokeCount";
        String sortDir = "asc".equalsIgnoreCase(q.getSortDir()) ? "asc" : "desc";
        int page = q.page();
        int size = q.size();
        int offset = (page - 1) * size;
        // 时间窗口统一由 resolveRange 解析：支持 startTime/endTime 与 rangeDays 两种写法
        Range r = resolveRange(q);
        List<CapabilityDetailRowVO> list =
                mapper.selectDetailPage(type, q.getTenantId(), q.getName(), r.start, r.end, sortBy, sortDir, offset, size);
        long total = mapper.countDetail(type, q.getTenantId(), q.getName());
        return new PageResult<>(list, total, page, size);
    }

    /**
     * 单条能力项明细（含每日趋势）。未命中返回 null，由 Controller 转 1001。
     */
    public CapabilityDetailInfoVO detailByName(CapabilityFilter f) {
        String type = normalizeType(f.getType());
        Range r = resolveRange(f);
        CapabilityItemBaseVO base = mapper.selectItemByName(type, f.getTenantId(), f.getName(), f.getCapCode(), r.start, r.end);
        if (base == null) {
            return null;
        }
        List<CapabilityDailyAggVO> aggs = mapper.selectItemDaily(base.getId(), type, r.start, r.end);

        CapabilityDetailInfoVO info = new CapabilityDetailInfoVO();
        info.setCapCode(base.getCapCode());
        info.setName(base.getName());
        info.setType(base.getType());
        info.setInvokeCount(base.getInvokeCount());
        info.setUserCount(base.getUserCount());
        info.setUseRatio(base.getUseRatio());
        info.setDescription(base.getDescription());
        info.setRecentActiveTime(base.getRecentActiveTime());
        info.setDaily(toTrendItems(aggs, false));
        return info;
    }

    /** 租户下拉选项（首项为「全部租户」）。 */
    public CapabilityTenantResultVO tenants() {
        List<CapabilityTenantVO> list = new ArrayList<>();
        list.add(buildTenant("", "全部租户"));
        list.add(buildTenant("t_001", "示例租户A"));
        list.add(buildTenant("t_002", "示例租户B"));
        CapabilityTenantResultVO vo = new CapabilityTenantResultVO();
        vo.setList(list);
        return vo;
    }

    private static CapabilityTenantVO buildTenant(String id, String name) {
        CapabilityTenantVO t = new CapabilityTenantVO();
        t.setId(id);
        t.setName(name);
        return t;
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
        List<String> pluginCodes = new ArrayList<>();
        List<String> skillCodes = new ArrayList<>();
        if (d.getItems() != null) {
            for (CapUsageItem it : d.getItems()) {
                // capCode 允许为空：按归类规则用 capName 兜底；两者都空则跳过该项
                String code = CapabilityIdentity.resolveCode(it.getCapCode(), it.getCapName());
                if (code == null) {
                    continue;
                }
                ensureCapability(code, it.getCapName(), it.getCapKind(), it.getCapVersion());
                mapper.upsertClientUsage(d, code, it.getCapKind(), flag, it.getCapVersion());
                if ("SKILL".equalsIgnoreCase(it.getCapKind())) {
                    skillCodes.add(code);
                } else {
                    pluginCodes.add(code);
                }
            }
        }
        // 清单外的该客户端能力：对应 flag 归零（清单内已由 upsert 置 1）。
        // 快照代表客户端当前完整集合，故插件/技能两表各自独立重置。
        mapper.resetClientUsageFlag(d.getClientId(), pluginCodes.isEmpty() ? null : pluginCodes, flag, "PLUGIN");
        mapper.resetClientUsageFlag(d.getClientId(), skillCodes.isEmpty() ? null : skillCodes, flag, "SKILL");
        return ApiResult.success();
    }

    /**
     * 查询某客户端当前在用 / 调用快照，回答「当前客户端正在使用哪些插件 / 技能」。
     *
     * <p>数据来自 {@code tbl_plugin_client_usage} / {@code tbl_skill_client_usage}，
     * 由直传上传（/upload/used、/upload/called）与埋点消费（安装/卸载/调用事件）共同维护。
     *
     * @param onlyUsed true=仅返回当前在使用(is_used=1)；false=返回全部快照行（含仅调用过）
     */
    public ApiResult<List<ClientUsageItemVO>> clientUsage(String clientId, boolean onlyUsed) {
        if (clientId == null || clientId.isBlank()) {
            return ApiResult.fail(1002, "clientId 必填");
        }
        List<ClientUsageItemVO> list = mapper.selectClientUsage(clientId, onlyUsed);
        return ApiResult.success(list);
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
