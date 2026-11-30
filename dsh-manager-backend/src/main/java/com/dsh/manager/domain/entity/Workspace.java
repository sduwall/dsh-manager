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
 * <p>{@code pluginIdsJson} / {@code skillsJson} 存 JSON 数组字符串，
 * 出参由 {@code WorkspaceVO} 解析为 List。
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

    /** 启用的 cordis 插件 id 白名单；空数组表示不裁剪（全量启用父 profile 插件）。 */
    @TableField("plugin_ids_json")
    private String pluginIdsJson;

    /** 该工作台可见的技能目录名；空数组表示沿用默认技能根。 */
    @TableField("skills_json")
    private String skillsJson;

    @TableField("sort_order")
    private Integer sortOrder;

    /** 1=上架 0=下架。 */
    private Integer status;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
