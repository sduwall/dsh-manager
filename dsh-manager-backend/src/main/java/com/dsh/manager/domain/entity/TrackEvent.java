package com.dsh.manager.domain.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 原始埋点明细（对应 {@code tbl_track_events}）。
 *
 * <p>只追加不更新：上报接口批量 {@code INSERT IGNORE}（{@code uk_msg_id} 保证幂等），
 * 业务消费任务按自增 {@code id} 顺序增量读取，看板禁止直接查询本表。
 */
@Data
public class TrackEvent {

    /** 自增主键，消费位点依据 */
    private Long id;

    /** 客户端 UUID，幂等键 */
    private String messageId;

    /** Segment 类型：track/page/identify/screen */
    private String type;

    /** 事件名 */
    private String event;

    private String appId;
    private String userId;
    private String userName;
    private String tenantId;
    private String tenantName;

    /** 客户端机器标识（必填） */
    private String clientId;

    /** 客户端 IP（必填） */
    private String clientIp;

    private String anonymousId;

    /** 事件发生时间（客户端 timestamp） */
    private LocalDateTime eventTime;

    /** 公共上下文 JSON 文本 */
    private String context;

    /** 业务自定义维度 JSON 文本 */
    private String properties;

    /** 服务端落库时间 */
    private LocalDateTime createTime;
}
