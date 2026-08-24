package com.dsh.manager.domain.vo;

import com.dsh.manager.domain.dto.EffectivePeriod;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 模型信息 VO：在实体基础上把 {@code effectivePeriods} 展开为结构化区间列表，便于前端编辑。
 */
@Data
public class ModelInfoVO {

    private Long id;

    private String displayModelId;
    private String realModelId;

    /** 生效时间区间列表（每天小时闭区间）；空列表表示全天生效 */
    private List<EffectivePeriod> effectivePeriods;

    private String remark;

    private String createBy;
    private String updateBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
