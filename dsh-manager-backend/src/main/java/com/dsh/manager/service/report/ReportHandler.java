package com.dsh.manager.service.report;

import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.enums.ReportType;

/**
 * 上报处理器。每种 {@link ReportType} 一个实现，由 {@link ReportDispatchService} 路由。
 */
public interface ReportHandler {

    /** 该处理器处理的上报类型。 */
    ReportType supports();

    /** 处理上报：主表 upsert/update + 明细日志写入（SYNC 同事务 / ASYNC 异步）。 */
    void handle(ReportRequest req);
}
