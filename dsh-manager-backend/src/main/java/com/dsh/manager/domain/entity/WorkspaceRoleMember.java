package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 工作台角色成员：一个角色可以包含多个 OIDC stable sub。 */
@Data
@TableName("tbl_workspace_role_member")
public class WorkspaceRoleMember {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("role_id")
    private Long roleId;

    @TableField("user_sub")
    private String userSub;

    @TableField("create_time")
    private LocalDateTime createTime;
}
