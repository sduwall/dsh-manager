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

    /** 版本分布统计（在线数/总数/占比，支持时间范围与租户筛选；data 结构见契约 6.3 data.list）。 */
    @GetMapping("/version")
    public ApiResult<VersionStatsResultVO> version(VersionStatsCondition cond) {
        return ApiResult.success(new VersionStatsResultVO(statsQueryService.versionDistribution(cond)));
    }
}
