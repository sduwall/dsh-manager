package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 埋点配置元数据（对应 {@code tbl_track_config}）。
 *
 * <p>由浏览器后台维护，SDK 通过 {@code GET /api/v1/track/config?appId=xxx} 低频拉取并本地缓存；
 * 事件开关与采样均由 SDK 本地判断，不满足直接丢弃，不产生上报请求。
 */
@Data
@TableName("tbl_track_config")
public class TrackConfig {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 应用标识，SDK 按 appId 拉取 */
    private String appId;

    /** 事件名，与上报 event 字段一致（event 为内部保留字，列名加 dsh_ 前缀） */
    @TableField("dsh_event")
    private String event;

    /** 事件中文说明 */
    private String eventDesc;

    /** 事件开关：1-采集 0-关闭 */
    private Integer enabled;

    /** 采样率 [0,1]，1=全采 */
    private BigDecimal sampleRate;

    /** 允许采集的维度白名单（JSON 数组文本），NULL=不限制 */
    private String allowDimensions;

    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
