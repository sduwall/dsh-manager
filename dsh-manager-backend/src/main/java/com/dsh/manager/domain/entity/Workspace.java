package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端工作台目录实体（对应 {@code tbl_workspace}）。
 *
 * <p>一个工作台 = 归属的 dsh profile + 启用的插件 id 白名单 + 技能集。
 * 与配方 {@code tbl_recipe} 分表：配方描述「装哪些包」，工作台描述「以什么身份运行」。
 *
 * <p>工作台共享归属 profile 的 node_modules（依赖不重复安装，比 profile 更轻量），
 * 隔离由客户端物化时写入的 cordis patch 层兑现：按插件 id 置 {@code disabled}
 * 裁剪启用范围、把技能根与会话存储根指向工作台目录。
 *
 * <p>插件白名单与技能集不再存在本表：改为 {@code tbl_profile_asset} 一能力一行
 * （见 {@link ProfileAsset}），出参仍由 {@code WorkspaceVO} 组装成数组，客户端契约不变。
 */
@Data
@TableName("tbl_workspace")
public class Workspace {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("workspace_code")
    private String workspaceCode;

    /** 归属的 dsh profile 名；工作台共享该 profile 的 node_modules。 */
    @TableField("profile_code")
    private String profileCode;

    @TableField("title_zh")
    private String titleZh;

    @TableField("title_en")
    private String titleEn;

    @TableField("desc_zh")
    private String descZh;

    @TableField("desc_en")
    private String descEn;

    /** 64x64 PNG 的 base64；空表示未配置图标。 */
    @TableField("icon_base64")
    private String iconBase64;

    /** 启用的 cordis 插件白名单与技能集见 {@code tbl_profile_asset}；此处只保留排序。 */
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
