package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.LocalCapabilityShare;
import org.apache.ibatis.annotations.Mapper;

/** 本地插件/技能共享目标 Mapper：条件查询交给 QueryWrapper。 */
@Mapper
public interface LocalCapabilityShareMapper extends BaseMapper<LocalCapabilityShare> {
}
