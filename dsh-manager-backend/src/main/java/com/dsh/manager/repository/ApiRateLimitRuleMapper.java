package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.ApiRateLimitRule;
import org.apache.ibatis.annotations.Mapper;

/**
 * 全局 API 限流规则 Mapper（MyBatis-Plus）。
 */
@Mapper
public interface ApiRateLimitRuleMapper extends BaseMapper<ApiRateLimitRule> {
}
