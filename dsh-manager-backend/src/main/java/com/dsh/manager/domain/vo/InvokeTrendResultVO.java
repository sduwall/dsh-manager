package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 使用趋势响应（双 Y 轴折线：调用次数 + 使用用户数）。
 */
@Data
public class InvokeTrendResultVO {

    private List<TrendItemVO> items;
}
