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

    /** 安装方式：market / npm / git / manual */
    @TableField("install_method")
    private String installMethod;

    /** 标签，逗号分隔 */
    @TableField("tags")
    private String tags;

    /** 封面图 URL */
    @TableField("cover")
    private String cover;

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
