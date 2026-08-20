package com.dsh.manager.service.log;

import com.dsh.manager.domain.entity.ClientSessionReportLog;
import com.dsh.manager.domain.enums.DualWriteMode;
import com.dsh.manager.repository.ClientSessionReportLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * SYNC 模式明细写入器：与主表同事务（{@code @Transactional} 由调用方/Service 层声明），
 * 明细失败抛出异常回滚主表，强一致。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SyncReportLogWriter implements ReportLogWriter {

    private final ClientSessionReportLogMapper logMapper;

    @Override
    public DualWriteMode supports() {
        return DualWriteMode.SYNC;
    }

    @Override
    public void write(ClientSessionReportLog log) {
        // 同事务内直接 insert；失败抛异常由 @Transactional 回滚主表
        logMapper.insertLog(log);
    }
}
