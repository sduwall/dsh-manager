package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 兼容性预检结果。 */
@Data
public class CompatCheckVO {

    /** 全部条目都兼容时为 true；有任何一条冲突即 false。 */
    private Boolean compatible = Boolean.TRUE;

    /** 目标区间归一化后的写法（{@code *} 表示未声明）。 */
    private String effectiveRange;

    /** 客户端运行时版本是否落在目标区间内；未传 dshVersion 时为 null（不判）。 */
    private Boolean runtimeAccepted;

    /** 冲突明细。 */
    private List<Conflict> conflicts = new ArrayList<>();

    /** 提示（例如目标未声明版本范围、条目缺失版本信息），不构成冲突。 */
    private List<String> notices = new ArrayList<>();

    @Data
    public static class Conflict {
        /** 条目展示名。 */
        private String name;
        private String capType;
        /** 该条目要求的区间。 */
        private String itemRange;
        /** 目标（工作台/配方）的区间。 */
        private String targetRange;
        /** 两个区间的交集；为 null 表示完全不相交。 */
        private String overlap;
        /** 可直接展示给运营的一句话原因。 */
        private String reason;
    }
}
