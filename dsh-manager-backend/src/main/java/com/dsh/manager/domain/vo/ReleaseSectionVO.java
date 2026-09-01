package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 版本更新内容分节（新增功能 / 修复 / 其他变动）。
 *
 * <p>{@code items} 保留 Markdown 行内语法（加粗、行内代码、链接），由各端自行渲染；
 * 服务端同时下发 {@code ReleaseNoteVO#contentHtml} 供无 Markdown 能力的客户端直接使用。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReleaseSectionVO {

    /** 分节 key：FEATURE / FIX / OTHER */
    private String key;

    /** 分节展示名：新增功能 / 修复 / 其他变动 */
    private String label;

    /** 条目列表（Markdown 行内语法原文） */
    private List<String> items;

    public ReleaseSectionVO(String key, String label) {
        this.key = key;
        this.label = label;
        this.items = new ArrayList<>();
    }
}
