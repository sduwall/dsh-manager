package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 版本修正工单的「上报设备」明细（对应 {@code tbl_compat_fix_reporter}）。
 *
 * <p>同一个问题往往被多台客户端各自撞到。工单按语义指纹合并成一张，但每台设备的
 * 上报次数与最近一次报错要单独留痕：管理员据此判断是「个别机器环境异常」还是
 * 「整个目录都配错了」。所以不做成一列字符串，而是每设备一行（唯一 request_id + client_id）。
 */
@Data
@TableName("tbl_compat_fix_reporter")
public class CompatFixReporter {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("request_id")
    private Long requestId;

    /** 上报设备标识（硬件 MAC）；拿不到时统一记 unknown。 */
    @TableField("client_id")
    private String clientId;

    @TableField("client_user")
    private String clientUser;

    @TableField("profile_code")
    private String profileCode;

    /** 该设备的上报次数。 */
    @TableField("report_count")
    private Integer reportCount;

    @TableField("first_report_time")
    private LocalDateTime firstReportTime;

    @TableField("last_report_time")
    private LocalDateTime lastReportTime;

    /** 最近一次报错片段（不同机器的日志路径不同，保留各自现场便于对比）。 */
    @TableField("last_error")
    private String lastError;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
