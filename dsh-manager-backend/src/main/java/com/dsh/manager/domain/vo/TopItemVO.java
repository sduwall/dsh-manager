package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 使用热度 TOP10 数据点。
 */
@Data
public class TopItemVO {

    /** 排名（1-based） */
    private int rank;

    /** 插件/技能名称 */
    private String name;

    /** 所属类型 */
    private String type;

    /** 调用次数 */
    private long invokeCount;

    /** 使用用户数 */
    private int userCount;
}
