package com.dsh.manager.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 反馈列表解析后的时间范围（服务端解析字符串后下传，避免 SQL 层做字符串时间转换）。
 */
@Data
@AllArgsConstructor
public class FeedbackTimeRange {

    /** 提交时间起 */
    private LocalDateTime start;
    /** 提交时间止 */
    private LocalDateTime end;
    /** 更新时间起 */
    private LocalDateTime updateStart;
    /** 更新时间止 */
    private LocalDateTime updateEnd;
    /** 回复时间起 */
    private LocalDateTime replyStart;
    /** 回复时间止 */
    private LocalDateTime replyEnd;

    /** 全部为空（无时间筛选）。 */
    public boolean isEmpty() {
        return start == null && end == null
                && updateStart == null && updateEnd == null
                && replyStart == null && replyEnd == null;
    }
}
