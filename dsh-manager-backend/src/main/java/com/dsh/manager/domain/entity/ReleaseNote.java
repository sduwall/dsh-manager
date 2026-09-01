package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 版本发布说明实体（对应 {@code tbl_release_note}）。
 *
 * <p>更新内容以 Markdown 原文存储（唯一真实源），分节与 HTML 由服务端
 * {@code MarkdownRenderUtil} 在查询时实时生成，不落库，避免格式变更带来的数据迁移。
 *
 * <p>注意：{@code latest / newFlag} 不落库，查询时计算（集群多实例一致性考虑）。
 */
@Data
@TableName("tbl_release_note")
public class ReleaseNote {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 版本号（x.y.z，全局唯一） */
    @TableField("dsh_version")
    private String version;

    /** 版本标题 */
    @TableField("dsh_title")
    private String title;

    /** 发布日期（展示用） */
    private LocalDate releaseDate;

    /** 更新内容 Markdown 原文 */
    @TableField("dsh_content_md")
    private String contentMd;

    /** 状态：DRAFT / PUBLISHED / OFFLINE */
    @TableField("dsh_status")
    private String status;

    /** 发布时间（未发布为 NULL） */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime publishTime;

    /** 逻辑删除标记：1=有效，0=已删除 */
    private Integer isEnabled;

    private String createBy;
    private String updateBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
