package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 安装记录明细行（管控端「能力分析 → 安装记录」）。
 *
 * <p>数据来自 {@code tbl_plugin_install_log} / {@code tbl_skill_install_log} 的原始事件行，
 * 插件与技能两张表 UNION ALL 后按 {@code install_time} 倒序分页。
 *
 * <p>与聚合接口（{@code /overview}、{@code /detail}）的区别：这里不做任何 sum/count，
 * 一行就是客户端上报的一次安装/卸载操作，因此可以带上单次操作的
 * <b>安装耗时</b>（{@code installDurationMs}）与<b>仓库地址</b>（{@code registryUrl}）。
 * 旧客户端没有上报这两列时为 null，前端显示「-」，不代表 0 毫秒。
 */
@Data
public class CapabilityInstallLogVO {

    /** 安装日志主键（插件表与技能表各自自增，仅作行标识，跨表不唯一） */
    private Long id;

    /** PLUGIN 插件 / SKILL 技能 */
    private String capKind;

    /** 能力编码（目录唯一键） */
    private String capCode;

    /** 能力名称（客户端上报的展示名，旧数据可能为空，前端回退展示 capCode） */
    private String capName;

    /** 本次安装/卸载的版本号 */
    private String capVersion;

    /** 来源：LOCAL 本机安装 / CATALOG 目录安装（旧数据可能为空） */
    private String capSource;

    /** 安装入参（npm 包名或本地包文件名），用于定位这次装的是哪个包 */
    private String packageSpec;

    /** 实际命中的仓库地址；本地包/目录安装为 null */
    private String registryUrl;

    /** 安装耗时（毫秒，客户端实测 wall-clock）；旧客户端未上报为 null */
    private Long installDurationMs;

    /** 1 安装 / 0 卸载 */
    private Integer installAction;

    /** 1 成功 / 0 失败 */
    private Integer installStatus;

    /** 操作发生时间（客户端上报的真实时间，补报场景下不是入库时间） */
    private LocalDateTime installTime;

    /** 卸载时间（仅卸载事件有值） */
    private LocalDateTime uninstallTime;

    /** 客户端标识（MAC 或持久化设备 ID） */
    private String clientId;

    /** 上报时客户端 IP */
    private String clientIp;

    /** 上报时用户名称（为空表示旧客户端未携带） */
    private String userName;

    /** dsh 环境 / Profile 名（空串表示未指定） */
    private String profile;
}