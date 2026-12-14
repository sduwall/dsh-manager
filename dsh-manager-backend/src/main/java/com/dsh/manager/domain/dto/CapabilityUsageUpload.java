package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.Data;

import java.util.List;

/**
 * 客户端上传「当前在用 / 当前调用」快照。
 *
 * <p>客户端上报其当前装了/在用的 plugin·skill 清单（{@code items}），
 * 以及当前正在调用的清单（由不同接口区分）。必带 {@code clientId} 与 {@code clientIp}。
 *
 * <p>{@code profile} 是上报时的 dsh 环境（Profile 名，如 {@code web}），
 * 与 clientId 一起构成快照的唯一维度：同一台机器在不同 Profile 下的清单互不覆盖。
 * 老客户端不传该字段时按空串处理，管控端显示为「未指定」。
 */
@Data
public class CapabilityUsageUpload {

    /**
     * 客户端/机器标识（必填）：物理网卡 MAC 优先，取不到时回退持久化设备 ID。
     *
     * <p>历史口径就是 MAC，因此继续以 MAC 作为 clientId；为避免 WSL/Hyper-V、VPN、
     * 蓝牙等虚拟网卡导致标识漂移，桌面端会先过滤虚拟网卡再选物理网卡。
     */
    private String clientId;

    /**
     * 客户端 MAC 地址（选填，管控端「设备」列展示用）。
     *
     * <p>不参与任何唯一键。正常上报时与 clientId 一致；clientId 回退成设备 ID 的
     * 极端情况下，它仍然能告诉管控端这是哪张网卡。
     */
    private String clientMac;

    /**
     * 持久化设备 ID（选填，仅用于历史数据迁移）。
     *
     * <p>clientId 曾短暂改用 dev- 开头的持久化设备 ID。改回 MAC 后，客户端继续上报
     * 这个值，服务端据此把历史 dev- 行合并回当前 MAC，避免同一台机器留下两行。
     */
    private String deviceId;

    /** 客户端 IP（必填） */
    private String clientIp;

    /** 当前 dsh 环境 / Profile 名（选填；为空按空串「未指定」落库） */
    private String profile;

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

    /** 当前在用 / 当前调用的能力清单（编码 + 类型） */
    private List<CapUsageItem> items;

    /** 单个能力项（编码 + 类型） */
    @Data
    public static class CapUsageItem {
        /**
         * 插件/技能编码（可为空）。
         *
         * <p>为空时按 {@code CapabilityIdentity} 归类规则用 {@code capName} 兜底作为身份码；
         * 两者都为空则跳过该项。
         */
        private String capCode;

        /** 插件/技能名称（capCode 为空时作为兜底身份，选填但建议传） */
        private String capName;

        /** PLUGIN / SKILL */
        private String capKind;

        /** 版本号（必填；为空 / 空白的项会被忽略，不写入能力目录与客户端快照） */
        private String capVersion;

        /** 能力来源：LOCAL=客户端本地安装，空=管控端目录 */
        private String capSource;
    }
}
