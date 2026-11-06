package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.List;

/**
 * 通用配置「块」：{@code dict_type_name} 相同的一组配置项，前端按此结构渲染一个卡片。
 *
 * <p>控件怎么显示（显示名、控件类型、范围、下拉选项、说明）由前端按 {@code key}
 * 从内置 schema 查；本 VO 只返回表里的真实数据，表里不存任何控件元数据。
 */
@Data
public class DictBlockVO {

    /** 块标识，即 dict_type_name。 */
    private String type;

    /** 块标题，即 dict_type_name。 */
    private String title;

    /** 块排序（按首次出现顺序）。 */
    private Integer sort;

    private List<Item> items;

    /** 块内的一个配置项：一行字典记录。 */
    @Data
    public static class Item {
        /** 字典行主键，仅用于展示定位。 */
        private Long id;
        /** 配置名称，即 dict_type_code；保存时作为提交的字段名。 */
        private String key;
        /** 当前配置值，即 dict_value。 */
        private String value;
    }
}
