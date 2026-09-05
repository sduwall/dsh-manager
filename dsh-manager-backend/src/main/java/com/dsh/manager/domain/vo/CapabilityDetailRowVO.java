package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 明细页行（与表格列对齐）。
 */
@Data
public class CapabilityDetailRowVO {

    /** 能力编码（同名能力项靠它区分展示；空码项已兜底为 capName） */
    private String capCode;

    /** 插件/技能名称 */
    private String name;

    /** 所属类型 */
    private String type;

    /** 调用量 */
    private long invokeCount;

    /** 使用用户数 */
    private long userCount;

    /** 安装成功率 %（窗口内无安装时为 null，区别于"装了但全失败"=0） */
    private Double useRatio;
}
