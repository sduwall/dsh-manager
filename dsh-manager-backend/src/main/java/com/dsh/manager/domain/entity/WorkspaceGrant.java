package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工作台授权行（对应 {@code tbl_workspace_grant}）。
 *
 * <p>一条授权 = 一个 (工作台, 主体, 权限) 组合。按行存储而非把用户 sub 列表
 * 塞进工作台表的 JSON 列：用户量大时不重复存储、可按主体精确命中索引、
 * 编辑单个主体不会整列覆盖。管理授权隐含使用，判定见 {@code WorkspaceAcl}。
 */
@Data
@TableName("tbl_workspace_grant")
public class WorkspaceGrant {

    public static final String TYPE_ROLE = "ROLE";
    public static final String TYPE_USER = "USER";
    /** 工作台本地角色：principal_id 为 tbl_workspace_role.role_code，仅在该工作台内生效。 */
    public static final String TYPE_WORKSPACE_ROLE = "WORKSPACE_ROLE";
    public static final String PERM_MANAGE = "MANAGE";
    public static final String PERM_USE = "USE";

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("workspace_id")
    private Long workspaceId;

    /** 主体类型：ROLE=全局角色编码 / USER=用户 stable sub / WORKSPACE_ROLE=工作台本地角色编码。 */
    @TableField("principal_type")
    private String principalType;

    /** 角色编码或用户 stable sub。 */
    @TableField("principal_id")
    private String principalId;

    /** 权限：MANAGE=可管理（隐含使用） / USE=仅可使用。 */
    private String permission;

    @TableField("create_time")
    private LocalDateTime createTime;
}
