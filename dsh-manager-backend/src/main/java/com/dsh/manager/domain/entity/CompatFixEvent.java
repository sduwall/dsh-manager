package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 版本修正工单的状态流转轨迹（对应 {@code tbl_compat_fix_event}）。
 *
 * <p>只追加不修改：谁（CLIENT/ADMIN/SYSTEM）在什么时间把工单从哪个状态改到哪个状态、
 * 附了什么说明。审核类操作必须留痕，出问题时才能回答「这次改动是谁批的」。
 */
@Data
@TableName("tbl_compat_fix_event")
public class CompatFixEvent {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("request_id")
    private Long requestId;

    /** 流转前状态；首次创建为 null。 */
    @TableField("from_status")
    private String fromStatus;

    @TableField("to_status")
    private String toStatus;

    /** CLIENT / ADMIN / SYSTEM。 */
    @TableField("actor_type")
    private String actorType;

    /** 管理员 sub 或客户端标识。 */
    @TableField("actor_id")
    private String actorId;

    @TableField("actor_name")
    private String actorName;

    private String comment;

    @TableField("create_time")
    private LocalDateTime createTime;
}
