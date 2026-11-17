package com.dsh.manager.service.log;

import com.dsh.manager.common.ExceptionTruncator;
import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReportLog;
import com.dsh.manager.domain.enums.DualWriteMode;
import com.dsh.manager.domain.enums.ReportType;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.service.session.OnlineDurationResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 上报明细日志 Service。
 *
 * <p>构建明细实体（含 exceptionInfo 8KB 截断），按 {@code dual-write-mode} 选择对应 {@link ReportLogWriter}。
 * 采样判定（SAMPLED 模式）由心跳处理器决定是否调用本 Service。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportLogService {

    private final List<ReportLogWriter> writers;
    private final ClientReportProperties properties;
    private final OnlineDurationResolver onlineDurationResolver;

    private Map<DualWriteMode, ReportLogWriter> writerMap;

    /**
     * 初始化写入器映射（Spring 注入后由构造完成后填充）。
     */
    private Map<DualWriteMode, ReportLogWriter> writerMap() {
        if (writerMap == null) {
            writerMap = writers.stream()
                    .collect(Collectors.toMap(ReportLogWriter::supports, Function.identity()));
        }
        return writerMap;
    }

    /**
     * 写入一条上报明细流水。
     *
     * @param req       上报请求
     * @param sessionId 会话主表 ID（关联）
     * @param reportType 上报类型
     */
    public void insertLog(ReportRequest req, Long sessionId, ReportType reportType) {
        ClientSessionReportLog log = new ClientSessionReportLog();
        log.setSessionId(sessionId);
        log.setReportType(reportType.name());
        log.setClientId(req.getClientId());
        log.setApiKey(req.getApiKey());
        log.setUserId(req.getUserId());
        log.setUserName(req.getUserName());
        log.setDepartment(req.getDepartment());
        log.setTenantId(req.getTenantId());
        log.setUserIp(req.getUserIp());
        log.setClientVersion(req.getClientVersion());
        log.setLoginTime(req.getLoginTime());
        log.setCloseTime(req.getCloseTime());
        // 在线时长按配置取服务端计算值或客户端上报值；CLOSE 以 closeTime 为端点，其余以 reportTime
        log.setOnlineDuration(onlineDurationResolver.resolve(req,
                reportType == ReportType.CLOSE ? req.getCloseTime() : req.getReportTime()));
        // exceptionInfo 超过 8KB 截断并 WARN（需求 5.5 第 7 条）
        log.setExceptionInfo(ExceptionTruncator.truncate(req.getExceptionInfo()));
        log.setReportTime(req.getReportTime());

        ReportLogWriter writer = writerMap().get(properties.getDualWriteMode());
        if (writer == null) {
            throw new BizException(ErrorCode.INTERNAL_ERROR,
                    "未找到双写模式对应的写入器: " + properties.getDualWriteMode());
        }
        writer.write(log);
    }

    /**
     * 写入服务端生成的超时明细（report_type=TIMEOUT）。
     *
     * @param clientId       客户端标识
     * @param loginTime      登录时间
     * @param sessionId      会话主表 ID
     * @param closeTime      关闭时间（=last_heartbeat_time）
     * @param onlineDuration 末次在线时长
     */
    public void insertTimeoutLog(String clientId, java.time.LocalDateTime loginTime, Long sessionId,
                                 java.time.LocalDateTime closeTime, Long onlineDuration) {
        writeServerLog(ReportType.TIMEOUT, clientId, loginTime, sessionId, closeTime, onlineDuration);
    }

    /**
     * 写入服务端生成的「新会话接续」明细（report_type=SUPERSEDED）。
     * 与 TIMEOUT 共用落库实现，仅类型不同，便于统计口径区分异常与非异常退出。
     */
    public void insertSupersededLog(String clientId, java.time.LocalDateTime loginTime, Long sessionId,
                                    java.time.LocalDateTime closeTime, Long onlineDuration) {
        writeServerLog(ReportType.SUPERSEDED, clientId, loginTime, sessionId, closeTime, onlineDuration);
    }

    /** 服务端生成事件（无客户端上报请求体）的明细落库公共实现。 */
    private void writeServerLog(ReportType type, String clientId, java.time.LocalDateTime loginTime,
                                Long sessionId, java.time.LocalDateTime closeTime, Long onlineDuration) {
        ClientSessionReportLog log = new ClientSessionReportLog();
        log.setSessionId(sessionId);
        log.setReportType(type.name());
        log.setClientId(clientId);
        log.setLoginTime(loginTime);
        log.setCloseTime(closeTime);
        log.setOnlineDuration(onlineDuration);
        log.setReportTime(closeTime);

        ReportLogWriter writer = writerMap().get(properties.getDualWriteMode());
        if (writer == null) {
            throw new BizException(ErrorCode.INTERNAL_ERROR,
                    "未找到双写模式对应的写入器: " + properties.getDualWriteMode());
        }
        writer.write(log);
    }
}
