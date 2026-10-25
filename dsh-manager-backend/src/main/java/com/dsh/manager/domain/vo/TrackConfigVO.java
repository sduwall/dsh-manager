package com.dsh.manager.domain.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * SDK 拉取的单个事件采集配置。
 *
 * <p>SDK 本地缓存后自行判断：{@code enabled=false} 或未命中采样直接丢弃，不产生上报请求。
 */
@Data
public class TrackConfigVO {

    /** 事件名 */
    private String event;

    /** 事件说明 */
    private String eventDesc;

    /** 是否采集 */
    private boolean enabled;

    /** 采样率 [0,1]，1=全采 */
    private BigDecimal sampleRate;

    /** 允许采集的维度白名单；null=不限制 */
    private List<String> allowDimensions;
}
