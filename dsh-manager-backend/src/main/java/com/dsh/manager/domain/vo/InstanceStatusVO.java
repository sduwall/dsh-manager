package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 单个后端实例的摘要（「运行状态」列表的一行）。
 *
 * <p>数据来自该实例自己写的心跳行，不是管理端探测出来的：多实例部署下只有实例自己
 * 最清楚本机的堆、磁盘与连接池，管理端无法远程读取这些指标。
 */
@Data
public class InstanceStatusVO {

    /** 主机名:端口。 */
    private String instanceId;

    /** 服务名（spring.application.name），页面按它分组，不把不同后端揉在一起。 */
    private String serviceName;

    private String hostname;

    private String ip;

    private Integer port;

    private String version;

    private LocalDateTime startTime;

    private LocalDateTime heartbeatTime;

    /** 心跳是否新鲜（阈值内）；false 时 status 固定为 OFFLINE。 */
    private boolean online;

    /** 距上次心跳的秒数，便于一眼看出「刚掉线」还是「早就没了」。 */
    private long heartbeatAgeSeconds;

    /** OK / WARN / DOWN / OFFLINE。 */
    private String status;

    /** 最差的那一项检查，列表页直接显示，省得点进去才知道哪儿坏了。 */
    private String worstCheckName;
    private String worstCheckDetail;

    private long heapUsedMb;
    private long heapMaxMb;
    private long uptimeSeconds;
    private long diskFreeMb;
    private long diskTotalMb;
    private long dbLatencyMs;
}
