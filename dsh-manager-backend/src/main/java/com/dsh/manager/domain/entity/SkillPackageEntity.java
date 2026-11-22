package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.EqualsAndHashCode;

/**
 * 技能包落盘元数据实体（对应 {@code tbl_skill_package}，V23 拆表）。
 *
 * <p>字段与 {@link PluginPackage} 完全一致，仅表名不同；与插件包各自按
 * (cap_code, version) 唯一，允许插件与技能同名同版本共存。
 */
@EqualsAndHashCode(callSuper = true)
@TableName("tbl_skill_package")
public class SkillPackageEntity extends PluginPackage {
}
