package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.CapabilityDetailQuery;
import com.dsh.manager.domain.dto.CapabilityFilter;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.CapabilityDetailInfoVO;
import com.dsh.manager.domain.vo.CapabilityDetailRowVO;
import com.dsh.manager.domain.vo.CapabilityOverviewVO;
import com.dsh.manager.domain.vo.CapabilityTenantResultVO;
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

    /** 租户下拉选项。 */
    @GetMapping("/tenants")
    public ApiResult<CapabilityTenantResultVO> tenants() {
        return ApiResult.success(capabilityService.tenants());
    }
}
