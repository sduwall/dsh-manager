package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.CapabilityDetailQuery;
import com.dsh.manager.domain.dto.CapabilityFilter;
import com.dsh.manager.domain.dto.CapabilityInstallLogQuery;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.CapabilityDetailInfoVO;
import com.dsh.manager.domain.vo.CapabilityDetailRowVO;
import com.dsh.manager.domain.vo.CapabilityInstallLogVO;
import com.dsh.manager.domain.vo.CapabilityOverviewVO;
import com.dsh.manager.domain.vo.CapabilityTenantResultVO;
import com.dsh.manager.domain.vo.ClientSummaryVO;
import com.dsh.manager.domain.vo.ClientUsageItemVO;
import com.dsh.manager.domain.vo.DistributionResultVO;
import com.dsh.manager.domain.vo.InstallTrendResultVO;
import com.dsh.manager.domain.vo.InvokeTrendResultVO;
import com.dsh.manager.domain.vo.TopResultVO;
import com.dsh.manager.service.capability.CapabilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 【插件与技能分析】总览 / 趋势 / 分布 / 明细 接口。
 *
 * <p>路径前缀 {@code /api/v1/capability}，统一响应体 {@code {code,message,data}}，
 * 鉴权沿用既有 Bearer Token（AuthFilter 已覆盖该前缀）。
 */
@RestController
@RequestMapping("/api/v1/capability")
@RequiredArgsConstructor
public class CapabilityController {

    private final CapabilityService capabilityService;

    /** 核心指标卡（4 块 + 环比）。 */
    @GetMapping("/overview")
    public ApiResult<CapabilityOverviewVO> overview(CapabilityFilter filter) {
        return ApiResult.success(capabilityService.overview(filter));
    }

    /** 使用热度 TOP10。 */
    @GetMapping("/top")
    public ApiResult<TopResultVO> top(CapabilityFilter filter,
                                      @RequestParam(required = false) String metric) {
        return ApiResult.success(capabilityService.top(filter, metric));
    }

    /** 安装趋势（柱 数量 + 折线 增长率）。 */
    @GetMapping("/trend/install")
    public ApiResult<InstallTrendResultVO> installTrend(CapabilityFilter filter,
                                                         @RequestParam(required = false) String metric) {
        return ApiResult.success(capabilityService.installTrend(filter, metric));
    }

    /** 使用趋势（双 Y 轴折线）。 */
    @GetMapping("/trend/invoke")
    public ApiResult<InvokeTrendResultVO> invokeTrend(CapabilityFilter filter) {
        return ApiResult.success(capabilityService.invokeTrend(filter));
    }

    /** 本地安装分布（区间 / 趋势）。 */
    @GetMapping("/distribution")
    public ApiResult<DistributionResultVO> distribution(CapabilityFilter filter,
                                                        @RequestParam(required = false) String metric) {
        return ApiResult.success(capabilityService.distribution(filter, metric));
    }

    /** 明细页（分页 + 排序）。 */
    @GetMapping("/detail")
    public ApiResult<PageResult<CapabilityDetailRowVO>> detail(CapabilityDetailQuery query) {
        return ApiResult.success(capabilityService.detail(query));
    }

    /** 单条能力项明细（含每日趋势）。未命中返回 1001。 */
    @GetMapping("/detail/by-name")
    public ApiResult<CapabilityDetailInfoVO> detailByName(CapabilityFilter filter) {
        CapabilityDetailInfoVO info = capabilityService.detailByName(filter);
        if (info == null) {
            return ApiResult.fail(1001, "未找到");
        }
        return ApiResult.success(info);
    }

    /**
     * 安装记录流水（插件 + 技能合并，按操作时间倒序分页）。
     *
     * <p>与 {@code /detail} 的区别：这里返回原始事件行，带客户端实测的
     * {@code installDurationMs} 与实际命中的 {@code registryUrl}；
     * type 不传 = 两类合并，action 不传 = 安装 + 卸载都要。
     */
    @GetMapping("/install/logs")
    public ApiResult<PageResult<CapabilityInstallLogVO>> installLogs(CapabilityInstallLogQuery query) {
        return ApiResult.success(capabilityService.installLogs(query));
    }

    /** 租户下拉选项。 */
    @GetMapping("/tenants")
    public ApiResult<CapabilityTenantResultVO> tenants() {
        return ApiResult.success(capabilityService.tenants());
    }

    /**
     * 「安装环境」下拉原始值（含空串「未指定」）。
     * 前端自行补「全部」首项；「全部」不传 profile，后端统计口径与改造前完全一致。
     */
    @GetMapping("/profiles")
    public ApiResult<List<String>> profiles() {
        return ApiResult.success(capabilityService.profileOptions());
    }

    /**
     * 某客户端当前「在用 / 调用」的能力清单（插件 + 技能 UNION）。
     * clientId 必填；onlyUsed=true 只返回 is_used=1 的行。
     * profile 选填：传 dsh 环境名则只看该环境的快照；不传则不过滤（兼容旧调用）。
     */
    @GetMapping("/client/usage")
    public ApiResult<List<ClientUsageItemVO>> clientUsage(
            @RequestParam String clientId,
            @RequestParam(required = false) String profile,
            @RequestParam(required = false, defaultValue = "false") boolean onlyUsed) {
        return capabilityService.clientUsage(clientId, profile, onlyUsed);
    }

    /** 上报过快照的客户端列表（按 clientId + profile 分行；关键字可匹配 clientId/clientIp/profile）。 */
    @GetMapping("/client/list")
    public ApiResult<PageResult<ClientSummaryVO>> clientList(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String profile,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        // service 已返回 ApiResult<PageResult<...>>，不能再包一层 success。
        // profile: 不传=全部环境（现状），空串=只看「未指定」，具体值=精确筛选。
        return capabilityService.clientSummaries(keyword, profile, page, size);
    }
}
