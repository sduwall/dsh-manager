package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 版本修正建议（服务端根据客户端上报生成，管理员可在审核时修订）。
 *
 * <p>两个改动面：
 * <ul>
 *   <li>{@link #assetPatches} —— 逐条把配方/工作台里的某个安装规格换成新版本，
 *       只替换 {@code fromSpec} 完全相等的行，因此重复执行也不会误伤别的包；</li>
 *   <li>{@link #targetRange} —— 目标配方/工作台的「适用 dsh 版本区间」，改完后配置期
 *       预检就能直接判出兼容性。</li>
 * </ul>
 */
@Data
public class CompatFixProposal {

    private List<Patch> assetPatches = new ArrayList<>();

    /** 建议写入目标的新区间，如 {@code >=0.2.2-rc.5 <0.2.3}。 */
    private String targetRange;

    /** 生成依据说明，给审核的人看。 */
    private String note;

    @Data
    public static class Patch {
        /** 原安装规格（精确匹配待替换行）。 */
        private String fromSpec;
        /** 新安装规格。 */
        private String toSpec;
    }
}
