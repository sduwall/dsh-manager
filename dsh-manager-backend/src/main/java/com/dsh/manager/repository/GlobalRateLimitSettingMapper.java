package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.GlobalRateLimitSetting;
import org.apache.ibatis.annotations.Mapper;

/**
 * 全局限流兜底设置 Mapper（MyBatis-Plus，单行 id=1）。
 */
@Mapper
public interface GlobalRateLimitSettingMapper extends BaseMapper<GlobalRateLimitSetting> {
}
