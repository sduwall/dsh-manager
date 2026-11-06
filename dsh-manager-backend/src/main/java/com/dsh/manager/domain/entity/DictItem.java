package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 通用配置字典项（tbl_dict）：一行 = 一个配置项。
 *
 * <p>表结构沿用既有字典表定义（11 列），不新增任何列：
 * <ul>
 *   <li>{@code dict_type_name} 相等的行在管控端归入同一个「块」；</li>
 *   <li>{@code dict_type_code} 是配置名称，也是前端提交时使用的字段名；</li>
 *   <li>{@code dict_value} 是配置值（纯字符串，varchar(100)）；</li>
 *   <li>{@code deleted} = 1 的行不展示、不保存。</li>
 * </ul>
 *
 * <p>控件的显示名 / 类型 / 范围 / 下拉选项由前端按 {@code dict_type_code} 内置，不落库；
 * 运行时只更新 {@code dict_value} 与更新时间、更新人。
 */
@Data
@TableName("tbl_dict")
public class DictItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 配置名称 / 编码。 */
    @TableField("dict_type_code")
    private String dictTypeCode;

    /** 配置值（纯字符串，最长 100 字符）。 */
    @TableField("dict_value")
    private String dictValue;

    /** 块名，相同值归为一个块。 */
    @TableField("dict_type_name")
    private String dictTypeName;

    @TableField("crt_usr_id")
    private String crtUsrId;

    @TableField("crt_usr")
    private String crtUsr;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;

    /** 0 有效 / 1 已删除（非 MP 逻辑删除字段，查询需显式过滤）。 */
    @TableField("deleted")
    private Integer deleted;

    @TableField("upt_usr_id")
    private String uptUsrId;

    @TableField("upt_usr")
    private String uptUsr;
}
