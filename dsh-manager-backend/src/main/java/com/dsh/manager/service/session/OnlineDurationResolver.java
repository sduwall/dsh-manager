package com.dsh.manager.service.session;

import com.dsh.manager.common.OnlineDurationCalculator;
import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.enums.OnlineDurationSource;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 在线时长取值器：按 {@code client.report.online-duration-source} 决定用服务端计算还是客户端上报值。
 *
 * <p>SERVER（默认）：忽略客户端 {@code onlineDuration}，按 loginTime 与端点时间计算；
 * CLIENT：沿用客户端上报值（前向兼容旧客户端），上报为空时回退服务端计算。
 */
@Component
@RequiredArgsConstructor
public class OnlineDurationResolver {

    private final ClientReportProperties properties;

    /**
     * 取上报（LOGIN/HEARTBEAT/CLOSE）的在线时长（秒）。
     *
     * @param req     上报请求
     * @param endTime 端点时间：LOGIN/HEARTBEAT 传 reportTime，CLOSE 传 closeTime
     */
    public long resolve(ReportRequest req, LocalDateTime endTime) {
        if (useClientValue() && req.getOnlineDuration() != null && req.getOnlineDuration() >= 0) {
            return req.getOnlineDuration();
        }
        return OnlineDurationCalculator.seconds(req.getLoginTime(), endTime);
    }

    /**
     * 取超时会话的在线时长（秒）。
     *
     * @param session   会话（含 loginTime 与末次上报的 online_duration）
     * @param closeTime 端点时间（=末次心跳时间）
     */
    public long resolveOnTimeout(ClientSessionReport session, LocalDateTime closeTime) {
        if (useClientValue() && session.getOnlineDuration() != null && session.getOnlineDuration() >= 0) {
            return session.getOnlineDuration();
        }
        return OnlineDurationCalculator.seconds(session.getLoginTime(), closeTime);
    }

    /** 当前是否采用客户端上报值。 */
    private boolean useClientValue() {
        return properties.getOnlineDurationSource() == OnlineDurationSource.CLIENT;
    }
}
