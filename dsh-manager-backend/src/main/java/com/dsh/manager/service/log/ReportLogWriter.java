package com.dsh.manager.service.log;

import com.dsh.manager.domain.entity.ClientSessionReportLog;
import com.dsh.manager.domain.enums.DualWriteMode;

/**
 * 明细日志写入器。
 *
 * <p>双写模式可配置（{@code client.report.dual-write-mode}）：
 * <ul>
 *   <li>SYNC：与主表同事务写入，明细失败回滚主表，强一致；</li>
 *   <li>ASYNC：明细经本地队列异步批量写入，主表实时性优先、明细最终一致。</li>
 * </ul>
 */
public interface ReportLogWriter {

    /**
     * 返回该写入器支持的双写模式。
     */
    DualWriteMode supports();

    /**
     * 写入一条上报明细流水。
     */
    void write(ClientSessionReportLog log);
}
