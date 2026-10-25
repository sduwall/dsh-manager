package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 单条能力项基础信息（by-name 接口取数用，待组装 daily 后转为 {@link CapabilityDetailInfoVO}）。
 */
@Data
public class CapabilityItemBaseVO {

    private Long id;
    private String capCode;
    private String name;
    private String type;
    private long invokeCount;
    private long userCount;
    /** 安装成功率 %（窗口内无安装记录时为 0.0） */
    private Double useRatio;
    /** 调用成功率 %（窗口内无调用记录时为 0.0） */
    private Double invokeSuccessRatio;
    private String description;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime recentActiveTime;
}
