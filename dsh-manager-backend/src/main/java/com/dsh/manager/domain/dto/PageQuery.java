package com.dsh.manager.domain.dto;

import com.dsh.manager.exception.ParamValidateException;
import lombok.Data;

/**
 * 分页查询基类。
 *
 * <p>page 从 1 起；size 默认 10，上限取「通用配置 · 最大每页条数」（{@link PageSizePolicy}，
 * 默认 100，可在管控端改），超上限返回 40001。
 */
@Data
public class PageQuery {

    private static final int DEFAULT_SIZE = 10;

    private Integer page;
    private Integer size;

    /** 校验并规范化分页参数；超上限/非法抛 40001。 */
    public void validate() {
        if (page != null && page < 1) {
            throw new ParamValidateException("page 必须 ≥ 1");
        }
        if (size != null) {
            int max = PageSizePolicy.max();
            if (size < 1 || size > max) {
                throw new ParamValidateException("size 必须在 1~" + max + " 之间");
            }
        }
    }

    public int page() {
        return page == null || page < 1 ? 1 : page;
    }

    public int size() {
        return size == null || size < 1 ? DEFAULT_SIZE : size;
    }
}
