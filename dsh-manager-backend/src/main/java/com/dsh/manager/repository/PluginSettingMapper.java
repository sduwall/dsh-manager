package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.PluginSetting;
import org.apache.ibatis.annotations.Mapper;

/**
 * 插件/技能分发设置 Mapper（MyBatis-Plus，键值为主键）。
 */
@Mapper
public interface PluginSettingMapper extends BaseMapper<PluginSetting> {
}
