package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 版本发布说明展示对象。
 *
 * <p>同时下发三种内容形态，满足不同端的能力差异：
 * <ul>
 *   <li>{@code contentMd}：Markdown 原文（契约要求，客户端可自行渲染）</li>
 *   <li>{@code sections}：服务端解析出的结构化分节（各端统一分组展示）</li>
 *   <li>{@code contentHtml}：服务端渲染并净化的 HTML（无 Markdown 能力端直接使用）</li>
 * </ul>
 *
 * <p>{@code latest / newFlag} 为查询时计算的标记，不落库。
 */
@Data
public class ReleaseNoteVO {

    private Long id;

    /** 版本号 */
    private String version;

    /** 版本标题 */
    private String title;

    /** 发布日期（yyyy-MM-dd） */
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "Asia/Shanghai")
    private LocalDate releaseDate;

    /** 发布时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime publishTime;

    /** 状态：DRAFT / PUBLISHED / OFFLINE */
    private String status;

    /** 状态中文名 */
    private String statusLabel;

    /** 是否为最新版本（按 semver 倒序 + 发布时间倒序取第一） */
    private boolean latest;

    /** 是否为近期新版本（发布时间在 newFlagDays 天内） */
    private boolean newFlag;

    /** 更新内容 Markdown 原文 */
    private String contentMd;

    /** 结构化分节（新增功能 / 修复 / 其他变动） */
    private List<ReleaseSectionVO> sections;

    /** 服务端渲染 + 净化的 HTML（可直接 v-html / WebView 展示） */
    private String contentHtml;

    private String createBy;
    private String updateBy;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
