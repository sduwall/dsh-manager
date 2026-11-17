package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.Recipe;
import org.apache.ibatis.annotations.Mapper;

/**
 * 配方广场目录 Mapper。过滤与排序在 {@code RecipeService} 用 QueryWrapper 完成。
 */
@Mapper
public interface RecipeMapper extends BaseMapper<Recipe> {
}
