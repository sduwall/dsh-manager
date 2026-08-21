package com.dsh.manager.service.report;

import com.dsh.manager.common.MacUtils;
import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.enums.ReportType;
import com.dsh.manager.exception.ParamValidateException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 上报分发 Service。
 *
 * <p>公共参数校验（reportType/clientId(MAC)/loginTime/reportTime 必填）后，按 {@link ReportType} 路由到对应处理器。
 */
@Slf4j
@Service
public class ReportDispatchService {

    private final Map<ReportType, ReportHandler> handlerMap;

    public ReportDispatchService(List<ReportHandler> handlers) {
        this.handlerMap = new EnumMap<>(ReportType.class);
        for (ReportHandler h : handlers) {
            handlerMap.put(h.supports(), h);
        }
        log.info("[ReportDispatch] 已注册处理器: {}", handlerMap.keySet());
    }

    /**
     * 分发上报请求。
     */
    public void dispatch(ReportRequest req) {
        validateCommon(req);
        ReportHandler handler = handlerMap.get(req.getReportType());
        if (handler == null) {
            throw new ParamValidateException("不支持的上报类型: " + req.getReportType());
        }
        handler.handle(req);
    }

    /**
     * 公共校验：reportType/clientId(MAC)/loginTime/reportTime 必填（缺失 40001）。
     */
    private void validateCommon(ReportRequest req) {
        if (req == null) {
            throw new ParamValidateException("上报请求不能为空");
        }
        if (req.getReportType() == null) {
            throw new ParamValidateException("reportType 不能为空");
        }
        if (req.getClientId() == null || req.getClientId().isBlank()) {
            throw new ParamValidateException("clientId 不能为空");
        }
        // clientId 为硬件 MAC 地址，保证硬件 ID 唯一
        if (!MacUtils.isValid(req.getClientId())) {
            throw new ParamValidateException("clientId 必须为合法 MAC 地址（如 AA:BB:CC:DD:EE:FF）");
        }
        // apiKey 必填：上报信息需携带并落库记录（审计/追溯）
        if (req.getApiKey() == null || req.getApiKey().isBlank()) {
            throw new ParamValidateException("apiKey 不能为空");
        }
        if (req.getLoginTime() == null) {
            throw new ParamValidateException("loginTime 不能为空");
        }
        if (req.getReportTime() == null) {
            throw new ParamValidateException("reportTime 不能为空");
        }
    }
}
