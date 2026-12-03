package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 兼容性预检请求：把「工作台/配方的适用版本区间」与「它引用的插件/技能各自要求的区间」放在一起，
 * 由后端一次算出结论，避免前端各写一套 semver 解析。
 *
 * <p>两种用法：
 * <ul>
 *   <li>配置时：传 {@code dshVersionRange}（正在编辑的工作台/配方）+ {@code items}，得到冲突清单；</li>
 *   <li>导入/启动前：再额外传 {@code dshVersion}（客户端当前运行时版本），得到「这台机器能不能用」。</li>
 * </ul>
 */
@Data
public class CompatCheckRequest {

    /** 正在编辑的工作台/配方的适用版本区间；空 / {@code *}=不限制。 */
    private String dshVersionRange;

    /** 客户端当前 dsh 运行时版本（如 {@code 0.2.2-rc.5}）；可空。 */
    private String dshVersion;

    /** 被引用的插件 / 技能。 */
    private List<Item> items = new ArrayList<>();

    @Data
    public static class Item {
        /** 展示名（插件 entry id / 包规格 / 技能目录名）。 */
        private String name;
        /** PLUGIN / SKILL；仅用于回显。 */
        private String capType;
        /** 该条目要求的 dsh 版本区间；空 / {@code *}=不限制。 */
        private String dshVersionRange;
    }
}
