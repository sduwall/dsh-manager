package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.TrackConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * 埋点配置元数据 Mapper（后台 CRUD + SDK 拉取）。
 */
@Mapper
public interface TrackConfigMapper extends BaseMapper<TrackConfig> {
}
