package com.dsh.manager.service.query;

import com.dsh.manager.common.VersionCompareUtil;
import com.dsh.manager.domain.dto.VersionStatsCondition;
import com.dsh.manager.domain.vo.ReleaseNoteVO;
import com.dsh.manager.domain.vo.VersionStatVO;
import com.dsh.manager.domain.vo.VersionStatsResultVO;
import com.dsh.manager.repository.ClientSessionReportMapper;
import com.dsh.manager.service.release.ReleaseNoteService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 版本分布统计：装机口径为主、流量口径为辅，两者共用同一筛选窗口。
 *
 * <p><b>口径</b>：
 * <ul>
 *   <li>装机（deviceCount/onlineCount）：每台设备取窗口内最后一次登录的版本归属，
 *       回答「现在谁在用哪个版本」；</li>
 *   <li>流量（sessionCount）：窗口内各版本会话行数，回答「这段时间有多活跃」；</li>
 *   <li>占比（ratio）= 该版本设备数 / 全部活跃设备数，分母固定、不随状态漂移；</li>
 *   <li>最新版本（latest）：与发布说明的最新已发布版本按 semver 比较，口径与「版本情况」页一致。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatsQueryService {

    private final ClientSessionReportMapper sessionMapper;
    private final ReleaseNoteService releaseNoteService;

    /** 版本号倒序比较器：新版本在前，非法版本号字典序兜底。 */
    private static final Comparator<VersionStatVO> VERSION_DESC =
            (a, b) -> VersionCompareUtil.compare(b.getClientVersion(), a.getClientVersion());

    /** 版本分布：设备数占比 + 在线设备 + 会话流量 + 最新标记 + 汇总 KPI。 */
    public VersionStatsResultVO versionDistribution(VersionStatsCondition cond) {
        // 防御性拷贝：mapper 可能返回不可变列表（如测试夹具），sort 需要可变副本。
        List<VersionStatVO> devices = new ArrayList<>(sessionMapper.selectDeviceVersionStats(cond));
        List<VersionStatVO> sessions = sessionMapper.selectSessionVersionStats(cond);

        // 会话次数按版本建索引，合并到装机结果（两口径共用筛选，版本集合以装机结果为准）。
        Map<String, Long> sessionByVersion = new HashMap<>();
        for (VersionStatVO s : sessions) {
            sessionByVersion.put(s.getClientVersion(), s.getSessionCount());
        }

        ReleaseNoteVO latest = releaseNoteService.latest();
        String latestVersion = latest == null ? null : latest.getVersion();

        long totalDevices = 0;
        long onlineDevices = 0;
        long sessionTotal = 0;
        for (VersionStatVO vo : devices) {
            vo.setSessionCount(sessionByVersion.getOrDefault(vo.getClientVersion(), 0L));
            totalDevices += vo.getDeviceCount();
            onlineDevices += vo.getOnlineCount();
            sessionTotal += vo.getSessionCount();
            vo.setLatest(latestVersion != null
                    && VersionCompareUtil.compare(vo.getClientVersion(), latestVersion) == 0);
        }

        final long grandTotal = totalDevices;
        for (VersionStatVO vo : devices) {
            double ratio = grandTotal == 0 ? 0 : (double) vo.getDeviceCount() / grandTotal;
            vo.setRatio(round3(ratio));
        }

        // 按版本号倒序展示，版本演进一目了然（不再按数量排序）。
        devices.sort(VERSION_DESC);

        long latestDevices = 0;
        if (latestVersion != null) {
            for (VersionStatVO vo : devices) {
                if (vo.isLatest()) {
                    latestDevices += vo.getDeviceCount();
                }
            }
        }
        double coverage = grandTotal == 0 ? 0 : (double) latestDevices / grandTotal;

        return new VersionStatsResultVO(devices, totalDevices, onlineDevices,
                sessionTotal, latestVersion, round3(coverage));
    }

    private static double round3(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
