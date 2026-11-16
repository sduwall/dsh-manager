package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 上报过能力快照的客户端汇总项（管控端「客户端快照」左侧列表）。
 *
 * <p>数据来自 {@code tbl_plugin_client_usage} / {@code tbl_skill_client_usage} 按
 * {@code client_id + profile} 聚合，插件与技能的数量合并计数；不含能力明细
 * （明细走 {@code GET /api/v1/capability/client/usage}）。同一台机器切换 dsh Profile
 * 上报会形成两行，互不覆盖。
 */
@Data
public class ClientSummaryVO {

    /** 客户端标识（优先物理网卡 MAC，取不到时回退持久化设备 ID） */
    private String clientId;

    /**
     * 客户端 MAC 地址（仅作展示辅助信息，可能为空）。
     *
     * <p>不参与分组与唯一键：MAC 可能因网卡切换变化，clientId 才是快照唯一键前导列。
     */
    private String clientMac;

    /** 最近一次上报的客户端 IP */
    private String clientIp;

    /** dsh 环境 / Profile 名（空串表示客户端未上报环境，管控端显示「未指定」） */
    private String profile;

    /** 上报时携带的用户 ID（同客户端多用户时取最大值，仅作展示） */
    private String userId;

    /** 上报时携带的用户名称（空表示旧客户端未携带用户信息） */
    private String userName;

    /** 当前在用能力数（is_used=1，插件 + 技能） */
    private Long usedCount;

    /** 当前调用中能力数（is_called=1，插件 + 技能） */
    private Long calledCount;

    /** 最近一次快照活跃时间 */
    private LocalDateTime lastActiveTime;
}
