package com.dsh.manager.service.query;

import com.dsh.manager.domain.dto.VersionStatsCondition;
import com.dsh.manager.domain.vo.VersionStatVO;
import com.dsh.manager.repository.ClientSessionReportMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 版本分布统计查询：主表按 client_version 聚合在线/历史会话数。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatsQueryService {

    private final ClientSessionReportMapper sessionMapper;

    /**
     * 版本分布：在线数/总数/占比（ratio=totalCount/全部版本总数，保留 3 位小数）。
     */
    public List<VersionStatVO> versionDistribution(VersionStatsCondition cond) {
        List<VersionStatVO> list = sessionMapper.selectVersionStats(cond);
        long totalAll = 0;
        for (VersionStatVO vo : list) {
            totalAll += vo.getTotalCount();
        }
        final long grandTotal = totalAll;
        for (VersionStatVO vo : list) {
            double ratio = grandTotal == 0 ? 0 : (double) vo.getTotalCount() / grandTotal;
            vo.setRatio(Math.round(ratio * 1000.0) / 1000.0);
        }
        return list;
    }
}
