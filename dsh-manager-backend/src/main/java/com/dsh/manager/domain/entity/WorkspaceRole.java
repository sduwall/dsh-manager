package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工作台本地角色（对应 {@code tbl_workspace_role}）。
 *
 * <p>角色只归属一个工作台，且显式标记场景编码；同一工作台内 role_code 唯一。
 * 角色编码创建后不变，授权行按编码引用，重命名只改显示名。
 */
@Data
@TableName("tbl_workspace_role")
public class WorkspaceRole {

    public static final String SCENE_WORKSPACE = "WORKSPACE";

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("workspace_id")
    private Long workspaceId;

    @TableField("scene_code")
    private String sceneCode;

    @TableField("role_code")
    private String roleCode;

    @TableField("role_name")
    private String roleName;

    private String description;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
