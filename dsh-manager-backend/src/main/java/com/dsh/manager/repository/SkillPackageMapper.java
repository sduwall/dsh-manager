package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.SkillPackageEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 技能包本地存储元数据 Mapper（{@code tbl_skill_package}，V23 从插件包表拆出）。
 */
@Mapper
public interface SkillPackageMapper extends BaseMapper<SkillPackageEntity> {
}
