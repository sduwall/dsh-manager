package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 插件 / 技能 / Recipe 市场目录实体（对应 {@code tbl_plugin_catalog}）。
 *
 * <p>该表由运营 / 开发者维护（服务端不依据上报自动改写），属于「真·可安装市场」的目录数据源。
 * 与能力分析日志表（tbl_plugin_*_log）解耦：日志负责统计，本表负责"有什么可装"。
 */
@Data
@TableName("tbl_plugin_catalog")
public class CatalogEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 能力唯一码，如 dsh-wall-notifier（安装/调用上报的 capCode 与之对应） */
    @TableField("cap_code")
    private String capCode;

    /**
     * 工作台引用标识：供「工作台管理」按能力目录勾选插件/技能时消费。
     * PLUGIN 条目填 cordis entry id（如 web-app），SKILL 条目填技能目录名（如 voice-review）。
     * 与 capCode、installSpec 分属不同命名空间，不可混用；空表示尚未关联。
     */
    @TableField("entry_id")
    private String entryId;

    @TableField("name")
    private String name;

    @TableField("description")
    private String description;

    /** PLUGIN / SKILL / RECIPE */
    @TableField("cap_type")
    private String capType;

    @TableField("version")
    private String version;

    @TableField("author")
    private String author;

    /** 下载 / 获取地址（git / npm / 市场详情页等） */
    @TableField("download_url")
    private String downloadUrl;

    /**
     * 真正的安装规格（交给 pnpm 的依赖规格），如
     * {@code @sduwall/dsh-wall-notifier}、{@code git+https://gitee.com/x/y.git}、{@code file:../pkg}。
     *
     * <p>与 {@link #capCode} 严格区分：capCode 是「能力唯一码」，用于能力分析上报的聚合键，
     * 本身未必是一个可安装的包名（例如 dsh-wall-notifier 未发布到 npm，真实包名是
     * {@code @sduwall/dsh-wall-notifier}）；installSpec 才是能真正被 pnpm 解析并安装的规格。
     * 为空表示该条目暂不可一键安装（前端置灰并提示用 downloadUrl 自行集成）。
     */
    @TableField("install_spec")
    private String installSpec;

    /** 安装方式：market / npm / git / manual */
    @TableField("install_method")
    private String installMethod;

    /** 标签，逗号分隔 */
    @TableField("tags")
    private String tags;

    /** 封面图 URL */
    @TableField("cover")
    private String cover;

    /** 访问条件 JSON（{@code AccessRule}）；空=不限制。V24 引入。 */
    @TableField("access_rule")
    private String accessRule;

    /**
     * 该条目要求的 dsh 运行时版本区间（{@code *}/空=不限制），如 {@code >=0.2.2-rc.5 <0.3.0}。
     * 配置工作台 / 配方时据此预判兼容性，避免客户端 install 时才被 dsh 拒绝。
     */
    @TableField("dsh_version_range")
    private String dshVersionRange;

    /** 1=上架 0=下架 */
    @TableField("status")
    private Integer status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @TableField("create_time")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @TableField("update_time")
    private LocalDateTime updateTime;
}
