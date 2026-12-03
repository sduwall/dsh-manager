package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.RecipeGrant;
import org.apache.ibatis.annotations.Mapper;

/**
 * 配方授权 Mapper。查询用 MyBatis-Plus 条件构造器：
 * 「按配方 id 集合取授权行」走 idx_recipe_id，回显与判定都是一次查询，无 N+1。
 */
@Mapper
public interface RecipeGrantMapper extends BaseMapper<RecipeGrant> {
}
