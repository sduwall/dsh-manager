package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 明细页行（与表格列对齐）。
 *
 * <p>两个成功率口径不同，不可混用：
 * <ul>
 *   <li>{@code useRatio} 安装成功率 = 安装成功次数 / 安装操作次数（ins_op=1）；</li>
 *   <li>{@code invokeSuccessRatio} 调用成功率 = invoke_status=1 的调用数 / 全部调用数。</li>
 * </ul>
 * 窗口内无对应事件时一律补 0.0（前端要求「时间范围内没有数据显示 0」，
 * 不再用 NULL 区分「没装过 / 没调用过」与「装了全失败 / 调了全失败」）。
 */
@Data
public class CapabilityDetailRowVO {

    /** 能力编码（同名能力项靠它区分展示；空码项已兜底为 capName） */
    private String capCode;

    /** 插件/技能名称 */
    private String name;

    /** 所属类型 */
    private String type;

    /** 调用量（含失败） */
    private long invokeCount;

    /** 使用用户数（调用日志去重用户） */
    private long userCount;

    /** 安装成功率 %（窗口内无安装记录时为 0.0） */
    private Double useRatio;

    /** 调用成功率 %（窗口内无调用记录时为 0.0） */
    private Double invokeSuccessRatio;
}
