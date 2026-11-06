package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 「块」的轻量元数据：配置量大时前端先拉这份清单做折叠 / 懒加载，
 * 展开某个块才请求该块的具体配置项，避免一次返回上万个控件。
 */
@Data
public class BlockMetaVO {

    /** 块标识，即 dict_type_name。 */
    private String type;

    /** 块标题，即 dict_type_name。 */
    private String title;

    /** 块排序（按首次出现顺序）。 */
    private Integer sort;

    /** 块内配置项数量。 */
    private Integer count;
}
