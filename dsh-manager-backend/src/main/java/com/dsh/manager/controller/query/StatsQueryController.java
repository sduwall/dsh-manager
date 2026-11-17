package com.dsh.manager.controller.query;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.VersionStatsCondition;
import com.dsh.manager.domain.vo.VersionStatsResultVO;
import com.dsh.manager.service.query.StatsQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 统计接口：版本分布统计（复用上报鉴权体系）。
 */
@RestController
@RequestMapping("/api/v1/client/stats")
@RequiredArgsConstructor
public class StatsQueryController {

    private final StatsQueryService statsQueryService;

    /**
     * 版本分布统计：装机分布（设备数/在线数/占比）+ 会话流量 + 最新版本覆盖率。
     *
     * <p>支持时间范围与租户筛选；status 参数为兼容旧调用保留，服务端已忽略。
     */
    @GetMapping("/version")
    public ApiResult<VersionStatsResultVO> version(VersionStatsCondition cond) {
        return ApiResult.success(statsQueryService.versionDistribution(cond));
    }
}
