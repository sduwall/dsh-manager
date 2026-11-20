package com.dsh.manager.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 目录变更事件（发往 Centrifugo 的 publication data）。
 *
 * <p>刻意只带「变了什么」而不带全量目录：客户端收到后重新拉 {@code /catalog/list}，
 * 避免缓存整份目录带来的状态漂移；离线 / 推送失败则由启动拉取和定时刷新兜底。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CatalogChangeEvent {

    /** OFFLINE = 下架 / 删除；UPDATED = 上架或版本 / 元数据变更。 */
    private String eventType;

    private String capCode;

    /** PLUGIN / SKILL / RECIPE。 */
    private String capType;

    private String version;

    /** 变更后的状态：1 上架，0 下架。 */
    private Integer status;

    /** epoch 毫秒，客户端用于日志与去重。 */
    private long eventTime;

    public static final String OFFLINE = "OFFLINE";
    public static final String UPDATED = "UPDATED";
}
