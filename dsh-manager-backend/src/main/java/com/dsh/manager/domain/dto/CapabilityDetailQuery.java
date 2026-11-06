package com.dsh.manager.domain.dto;

import com.dsh.manager.exception.ParamValidateException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 能力明细页查询（独立筛选 + 分页 + 排序）。
 *
 * <p>排序字段限定 {@code invokeCount / useRatio / invokeSuccessRatio}；未传或非法值
 * 回退默认（{@code useRatio DESC}，让有安装记录的能力项排在首屏）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CapabilityDetailQuery extends CapabilityFilter {

    private Integer page;
    private Integer size;

    /** 排序列：invokeCount / useRatio */
    private String sortBy;

    /** 排序方向：asc / desc */
    private String sortDir;

    /** 校验并规范化分页参数；超上限/非法抛 40001。 */
    public void validate() {
        if (page != null && page < 1) {
            throw new ParamValidateException("page 必须 ≥ 1");
        }
        if (size != null && (size < 1 || size > 100)) {
            throw new ParamValidateException("size 必须在 1~100 之间");
        }
    }

    public int page() {
        return page == null || page < 1 ? 1 : page;
    }

    public int size() {
        return size == null || size < 1 ? 20 : size;
    }
}
