package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 某客户端当前在用 / 调用快照项。
 *
 * <p>由 {@code tbl_plugin_client_usage} 与 {@code tbl_skill_client_usage} 联合查询得出，
 * 用于回答「当前客户端正在使用哪些插件 / 技能」。每一行同时带回该快照所属的
 * dsh 环境（Profile）与上报用户，供管控端能力清单逐行展示。
 */
@Data
public class ClientUsageItemVO {

    /** 插件 / 技能编码 */
    private String capCode;

    /** PLUGIN / SKILL */
    private String capKind;

    /** 能力名称（来自目录表，可能为 null） */
    private String capName;

    /** 版本号 */
    private String capVersion;

    /** dsh 环境 / Profile 名（空串表示客户端未上报环境，管控端显示「未指定」） */
    private String profile;

    /** 上报该快照的用户 ID（旧数据可能为 null） */
    private String userId;

    /** 上报该快照的用户名称（旧数据可能为 null） */
    private String userName;

    /** 客户端 MAC 地址（仅作展示辅助信息，可能为空） */
    private String clientMac;

    /** 当前是否在使用（已装 / 启用），1=是 0=否 */
    private Integer isUsed;

    /** 当前是否在调用，1=是 0=否 */
    private Integer isCalled;

    /** 最近活跃时间 */
    private LocalDateTime lastActiveTime;
}
