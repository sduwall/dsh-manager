package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 使用热度 TOP10 响应。
 */
@Data
public class TopResultVO {

    /** 排序依据：invokeCount / userCount（原样回显） */
    private String metric;

    private List<TopItemVO> items;
}
