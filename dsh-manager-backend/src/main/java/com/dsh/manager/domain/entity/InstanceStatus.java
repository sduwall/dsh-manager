package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 后端实例心跳与最近一次体检快照（{@code tbl_instance_status}）。
 *
 * <p>多实例部署下，「运行状态」页如果只看当前处理请求的那台机器，数据会随负载均衡
 * 抖动，且无法反映整体。这里让每个实例每 15s 覆盖写自己的一行（instance_id 唯一），
 * 管控端读取全部行即可得到「都有哪些实例、各自什么状态」，不需要额外的监控组件。
 *
 * <p>只保留最近一次快照：历史趋势交给日志/外部监控，表本身保持单行单实例，
 * 不会随运行时长膨胀；下线的机器由定时任务按心跳时间清理。
 */
@Data
@TableName("tbl_instance_status")
public class InstanceStatus {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 实例标识：主机名:端口，同一台机器多开不同端口视为不同实例。 */
    private String instanceId;

    /** 服务名（spring.application.name）：多类后端接入时页面按它分组，不再揉成一张表。 */
    private String serviceName;

    private String hostname;

    private String ip;

    private Integer port;

    /** 应用版本（jar 的 Implementation-Version，取不到时为 dev）。 */
    private String version;

    /** 进程启动时间，用于识别「悄悄重启过」。 */
    private LocalDateTime startTime;

    /** 最近一次心跳时间；超过阈值即视为离线。 */
    private LocalDateTime heartbeatTime;

    /** 最近一次体检快照（SystemStatusVO 的 JSON），供管控端展开明细。 */
    private String snapshotJson;

    private LocalDateTime createTime;
}
