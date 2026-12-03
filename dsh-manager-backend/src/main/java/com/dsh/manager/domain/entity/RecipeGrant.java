package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 配方授权行（对应 {@code tbl_recipe_grant}）。
 *
 * <p>一条授权 = 一个 (配方, 主体, 权限) 组合。按行存储而非把用户清单塞进 JSON 列：
 * 用户量大时不重复存储、可按主体精确命中索引，改一个主体不会整列覆盖。
 * 管理授权隐含使用，判定见 {@link com.dsh.manager.service.recipe.RecipeAcl}。
 *
 * <p>主体只有全局角色与用户两种：配方不像工作台那样有「本地角色」，
 * 多一层角色体系对「装哪些包」的目录维护没有收益。
 */
@Data
@TableName("tbl_recipe_grant")
public class RecipeGrant {

    public static final String TYPE_ROLE = "ROLE";
    public static final String TYPE_USER = "USER";
    public static final String PERM_MANAGE = "MANAGE";
    public static final String PERM_USE = "USE";

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("recipe_id")
    private Long recipeId;

    /** 主体类型：ROLE=全局角色编码 / USER=用户 stable sub。 */
    @TableField("principal_type")
    private String principalType;

    /** 角色编码或用户 stable sub。 */
    @TableField("principal_id")
    private String principalId;

    /** 权限：MANAGE=可维护（隐含使用） / USE=仅可使用。 */
    private String permission;

    @TableField("create_time")
    private LocalDateTime createTime;
}
