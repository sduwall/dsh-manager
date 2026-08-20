package com.dsh.manager.service.query;

import com.dsh.manager.config.ClientRedisProperties;
import com.dsh.manager.domain.dto.OnlineQueryCondition;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.vo.OnlineSummaryVO;
import com.dsh.manager.repository.ClientSessionReportMapper;
import com.dsh.manager.service.cache.OnlineZSetService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 实时在线监控查询：在线列表（分页 + 多维筛选）与在线概览（总数 + 按租户/部门/版本聚合）。
 *
 * <p>Redis 启用时在线总数走 ZSet {@code ZCARD}（O(1)），故障/关闭回退 DB；
 * 聚合与列表始终走主表（在线人数基数大时按需优化，见计划 2.4）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnlineQueryService {

    private final ClientSessionReportMapper sessionMapper;
    private final OnlineZSetService onlineZSetService;
    private final ClientRedisProperties redisProperties;

    /**
     * 在线列表：status=ONLINE 分页 + 多维筛选。
     */
    public PageResult<ClientSessionReport> listOnline(OnlineQueryCondition cond) {
        cond.validate();
        int offset = (cond.page() - 1) * cond.size();
        List<ClientSessionReport> list = sessionMapper.selectOnlinePage(cond, offset, cond.size());
        long total = sessionMapper.countOnline(cond);
        return new PageResult<>(list, total, cond.page(), cond.size());
    }

    /**
     * 在线概览：在线总数（Redis ZCARD，故障回退 DB）+ 按租户/部门/版本聚合。
     */
    public OnlineSummaryVO summary() {
        long total;
        if (redisProperties.isEnabled()) {
            total = onlineZSetService.countOnline();
            if (total < 0) {
                total = sessionMapper.countOnlineTotal();
            }
        } else {
            total = sessionMapper.countOnlineTotal();
        }

        OnlineSummaryVO vo = new OnlineSummaryVO();
        vo.setOnlineTotal(total);
        vo.setByTenant(sessionMapper.groupOnlineBy("tenant_id"));
        vo.setByDepartment(sessionMapper.groupOnlineBy("department"));
        vo.setByVersion(sessionMapper.groupOnlineBy("client_version"));
        return vo;
    }
}
