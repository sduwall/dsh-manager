package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.DictItem;
import org.apache.ibatis.annotations.Mapper;

/**
 * 通用配置字典 Mapper（MyBatis-Plus）。
 */
@Mapper
public interface DictMapper extends BaseMapper<DictItem> {
}
