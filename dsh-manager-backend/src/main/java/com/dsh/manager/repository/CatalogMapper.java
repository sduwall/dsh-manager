package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.CatalogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 市场目录 Mapper。过滤逻辑在 {@link com.dsh.manager.service.catalog.CatalogService} 用
 * MyBatis-Plus {@code QueryWrapper} 完成，本接口仅继承 BaseMapper 基础能力。
 */
@Mapper
public interface CatalogMapper extends BaseMapper<CatalogEntity> {
}
