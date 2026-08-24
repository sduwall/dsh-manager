package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 模型信息实体（对应 {@code tbl_model_info}）。
 *
 * <p>维护"显示模型 ID → 真实模型 ID"映射及生效时间区间；
 * {@code isEnabled} 为逻辑删除标记（1=有效，0=已删除），查询一律带该条件。
 */
@Data
@TableName("tbl_model_info")
public class ModelInfo {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 显示模型 ID（对外暴露） */
    private String displayModelId;

    /** 真实模型 ID（实际路由目标） */
    private String realModelId;

    /**
     * 生效时间区间（每天小时，闭区间，逗号分隔）。
     *
     * <p>如 {@code "1-4,10-15"} 表示每天 01:00~04:59 与 10:00~15:59 生效；为空表示全天生效。
     */
    private String effectivePeriods;

    private String remark;

    /** 逻辑删除标记：1=有效，0=已删除 */
    private Integer isEnabled;

    private String createBy;
    private String updateBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
