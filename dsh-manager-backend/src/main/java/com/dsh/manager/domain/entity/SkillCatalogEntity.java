package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.EqualsAndHashCode;

/**
 * 技能 / 配方市场目录实体（对应 {@code tbl_skill_catalog}，V23 拆表）。
 *
 * <p>字段与 {@link CatalogEntity} 完全一致，仅表名不同。拆表目的：让插件与技能
 * 可以使用同一个 cap_code（同一版本），各自表内唯一即可。MyBatis-Plus 会反射
 * 父类字段，故这里只覆盖表名，不重复声明字段。
 */
@EqualsAndHashCode(callSuper = true)
@TableName("tbl_skill_catalog")
public class SkillCatalogEntity extends CatalogEntity {
}
