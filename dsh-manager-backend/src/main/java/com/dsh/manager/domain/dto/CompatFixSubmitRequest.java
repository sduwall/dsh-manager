package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 客户端上报的版本修正请求。
 *
 * <p>客户端在 install 失败、且错误里出现 {@code incompatible with dsh} 时调用本合同。
 * 只上报事实（哪个条目要求什么区间、自己运行时是什么版本），<b>不直接改数据</b>；
 * 建议改法由服务端生成，最终必须管理员审核。
 */
@Data
public class CompatFixSubmitRequest {

    /** RECIPE / WORKSPACE。 */
    private String targetType;

    /** 配方码 / 工作台码（用码而不是 id，跨环境导入后 id 会变）。 */
    private String targetCode;

    private String profileCode;

    /** 客户端标识（通常是硬件 MAC，与服务端会话上报口径一致）。 */
    private String clientId;

    private String clientUser;

    /** 客户端自报的 dsh 运行时版本，如 0.2.2-rc.5。 */
    private String runtimeVersion;

    /** 冲突明细。 */
    private List<Issue> issues = new ArrayList<>();

    /** 客户端补充说明（可选）。 */
    private String comment;

    @Data
    public static class Issue {
        /** 安装规格，如 @deepseek-ai/dsh-web-app@0.2.0-rc.2。 */
        private String spec;

        /** 该条目要求的 dsh 区间，如 =0.2.0-rc.2。 */
        private String requiredRange;

        /** 目标（配方/工作台）声明的区间。 */
        private String targetRange;

        /** 客户端抓到的原始报错片段，便于管理员判断。 */
        private String errorMessage;
    }
}
