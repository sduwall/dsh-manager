package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 运行状态页要逐节点探测的依赖（{@code tbl_monitor_node}）。
 *
 * <p>为什么不放配置文件：节点增减是运维日常动作，写 YAML 意味着每次改完都要重启，
 * 而多实例部署下还得逐台重启；放库里由管控端维护，后端 10s 内自动生效。
 */
@Data
@TableName("tbl_monitor_node")
public class MonitorNode {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** MYSQL / REDIS。 */
    private String nodeType;

    private String host;

    private Integer port;

    /** 备注：主库 / 只读副本 / node-1，展示在检查项名字里。 */
    private String label;

    /** 1 参与探测；0 暂停（保留配置但不报警）。 */
    private Integer enabled;

    private Integer sortOrder;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
