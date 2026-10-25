package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 版本发布说明新增/编辑请求 DTO。
 *
 * <p>{@code publishNow=true} 时直接置为 PUBLISHED 并写 publish_time；
 * 否则保存为 DRAFT（草稿仅管理端可见）。
 */
@Data
public class ReleaseSaveRequest {

    /**
     * 版本号（全局唯一，仅校验非空，不做格式约束）。
     *
     * <p>说明：按需求仅做非空校验（{@code @NotBlank}），不再限制 semver 格式，
     * 以便容纳非标准版本号；列表排序仍由 {@code VersionCompareUtil#compare} 容错处理。
     */
    @NotBlank(message = "不能为空")
    @Size(max = 32, message = "长度不能超过 32")
    private String version;

    /** 版本标题 */
    @Size(max = 128, message = "长度不能超过 128")
    private String title;

    /** 发布日期（yyyy-MM-dd，选填，缺省取发布时间当天） */
    @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "格式应为 yyyy-MM-dd")
    private String releaseDate;

    /** 更新内容 Markdown 原文（必填） */
    @NotBlank(message = "不能为空")
    @Size(max = 20000, message = "长度不能超过 20000")
    private String contentMd;

    /** 是否立即发布，默认 false（存草稿） */
    private Boolean publishNow;
}
