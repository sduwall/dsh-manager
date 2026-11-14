package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;

/**
 * 客户端上传「安装/卸载事件」。
 *
 * <p>每次安装或卸载上报一条；必带 {@code clientId} 与 {@code clientIp}，
 * 其余身份信息选填。{@code capKind} 标识本次操作的对象是插件还是技能。
 */
@Data
public class CapabilityInstallUpload {

    /** 埋点 messageId（幂等键；埋点消费链路填充，直传接口留空） */
    private String messageId;

    /** 插件/技能编码（与目录一致；不存在时自动注册） */
    private String capCode;

    /** 插件/技能名称（注册时写入，可选） */
    private String capName;

    /** PLUGIN / SKILL */
    private String capKind;

    /** 版本号（上报时快照，可选；未传则信息表保留默认/已有值） */
    private String capVersion;

    /** 1-安装 0-卸载，默认安装 */
    private Integer installAction = 1;

    /** 1-成功 0-失败，默认成功 */
    private Integer installStatus = 1;

    /** 安装时间（yyyy-MM-dd HH:mm:ss，可选，默认当前） */
    private String installTime;

    /** 卸载时间（可选） */
    private String uninstallTime;

    /**
     * 租户ID（选填；对应数据库列 tenant_id）。
     *
     * <p>{@code @JsonAlias("tenant")} 保留旧字段名兼容：2026-09-06 之前的客户端上报的是
     * {@code tenant}，改名后仍能被正确解析，无需客户端同步升级。
     */
    @JsonAlias("tenant")
    private String tenantId;

    /** 用户 ID：服务端一律用 OIDC token 的 sub 覆盖，客户端传值不生效 */
    private String userId;

    /** 用户名：服务端一律用 OIDC token 的展示名覆盖，客户端传值不生效 */
    private String userName;

    /** 客户端/机器标识（必填） */
    private String clientId;

    /** 客户端 IP（必填） */
    private String clientIp;

    /** 当前 dsh 环境 / Profile 名（选填；仅作事实记录，不参与统计聚合） */
    private String profile;
}
