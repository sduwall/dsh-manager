package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 模型信息展示对象。
 */
@Data
public class ModelInfoVO {

    private Long id;

    private String displayModelId;

    private String realModelId;

    /** 模型类型，如 文本、多模态 */
    private String modelType;

    /** 生效时间区间列表（左闭右开，取值形如 {@code "1:00"}）；空列表表示全天生效 */
    private List<EffectivePeriodVO> effectivePeriods;

    private String remark;

    private String createBy;

    private String updateBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
