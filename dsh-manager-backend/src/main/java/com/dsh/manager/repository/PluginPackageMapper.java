package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.PluginPackage;
import org.apache.ibatis.annotations.Mapper;

/**
 * 插件包本地存储元数据 Mapper（MyBatis-Plus）。
 */
@Mapper
public interface PluginPackageMapper extends BaseMapper<PluginPackage> {
}
