package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * GET /v1/track/config 响应体。
 *
 * <p>{@code version} 为该 appId 下配置的最后更新时间戳，SDK 可据此判断本地缓存是否需要更新。
 */
@Data
public class TrackConfigResultVO {

    /** 应用标识 */
    private String appId;

    /** 配置版本（该 appId 下最大 update_time 的毫秒值），无配置时为 0 */
    private long version;

    /** 事件配置列表 */
    private List<TrackConfigVO> events;
}
