package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端配方广场目录实体（对应 {@code tbl_recipe}）。
 *
 * <p>一个配方 = 建议 profile 名 + N 个包 + 中英双语文案，与单包目录
 * {@code tbl_plugin_catalog} 分表。客户端只读上架项，管控端维护。
 * 包清单不再存本表：改为 {@code tbl_profile_asset}（owner_type=RECIPE）一包一行，
 * 出参由 {@code RecipeVO} 组装成数组，客户端契约不变。
 */
@Data
@TableName("tbl_recipe")
public class Recipe {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("recipe_code")
    private String recipeCode;

    @TableField("title_zh")
    private String titleZh;

    @TableField("title_en")
    private String titleEn;

    @TableField("desc_zh")
    private String descZh;

    @TableField("desc_en")
    private String descEn;

    @TableField("suggested_profile")
    private String suggestedProfile;

    @TableField("sort_order")
    private Integer sortOrder;

    /** 适用 dsh 版本区间（{@code *}/空=不限制），语义见 {@code DshVersionRange}。 */
    @TableField("dsh_version_range")
    private String dshVersionRange;

    /** 1=上架 0=下架。 */
    private Integer status;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
