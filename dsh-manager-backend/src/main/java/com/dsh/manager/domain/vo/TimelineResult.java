package com.dsh.manager.domain.vo;

import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.ClientSessionReportLog;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * 会话上报时序分页结果（含截断标记）。
 */
@Getter
@EqualsAndHashCode(callSuper = true)
public class TimelineResult extends PageResult<ClientSessionReportLog> {

    /** 是否达到单会话最大返回条数上限（前端提示缩小范围） */
    private final boolean truncated;

    public TimelineResult(java.util.List<ClientSessionReportLog> list, long total, int page, int size, boolean truncated) {
        super(list, total, page, size);
        this.truncated = truncated;
    }
}
