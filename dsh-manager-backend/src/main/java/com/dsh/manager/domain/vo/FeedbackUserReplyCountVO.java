package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/** 单个用户的回复数聚合行（MapKey 载体）。 */
@Data
public class FeedbackUserReplyCountVO {

    private String userId;

    private Integer cnt;

    /** 该用户最近一条对话消息时间（用于计算最近互动时间） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime lastTime;
}
