package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.SkillCatalogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 技能 / 配方市场目录 Mapper（{@code tbl_skill_catalog}，V23 从插件目录拆出）。
 */
@Mapper
public interface SkillCatalogMapper extends BaseMapper<SkillCatalogEntity> {
}
