package com.dsh.manager.service.query;

import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.entity.ClientSessionReportLog;
import com.dsh.manager.domain.vo.TimelineResult;
import com.dsh.manager.exception.SessionNotFoundException;
import com.dsh.manager.repository.ClientSessionReportLogMapper;
import com.dsh.manager.service.cache.SessionCacheService;
import com.dsh.manager.service.session.SessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 会话明细查询：单会话详情（Redis 会话缓存优先）与上报时序（明细表，命中 idx_client_login）。
 *
 * <p>时序查询限制单会话最大返回条数（{@code client.report.timeline-max-rows}，默认 5000），
 * 超出通过 {@link TimelineResult#isTruncated()} 提示前端缩小范围；会话不存在返回 40401。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionQueryService {

    private final SessionService sessionService;
    private final ClientSessionReportLogMapper logMapper;
    private final SessionCacheService sessionCacheService;
    private final ClientReportProperties properties;

    /**
     * 会话主表详情：Redis 会话缓存优先，未命中回查 DB 并回填；不存在返回 40401。
     */
    public ClientSessionReport getDetail(String clientId, LocalDateTime loginTime) {
        ClientSessionReport cached = sessionCacheService.getSession(clientId, loginTime);
        if (cached != null) {
            return cached;
        }
        ClientSessionReport session = sessionService.findByClientLogin(clientId, loginTime);
        if (session == null) {
            throw new SessionNotFoundException("会话不存在: " + clientId + "#" + loginTime);
        }
        return session;
    }

    /**
     * 上报时序：明细表按 client_id + login_time 查全量（LIMIT timelineMaxRows），内存分页。
     */
    public TimelineResult getTimeline(String clientId, LocalDateTime loginTime, int page, int size) {
        ClientSessionReport session = sessionService.findByClientLogin(clientId, loginTime);
        if (session == null) {
            throw new SessionNotFoundException("会话不存在: " + clientId + "#" + loginTime);
        }
        int limit = properties.getTimelineMaxRows();
        List<ClientSessionReportLog> all = logMapper.selectTimeline(clientId, loginTime, limit);
        boolean truncated = all.size() >= limit;

        int total = all.size();
        int from = Math.min((page - 1) * size, total);
        int to = Math.min(from + size, total);
        List<ClientSessionReportLog> pageList = all.subList(from, to);
        return new TimelineResult(pageList, total, page, size, truncated);
    }
}
