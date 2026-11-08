package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.AppPackage;
import org.apache.ibatis.annotations.Mapper;

/** 客户端安装包 Mapper（单表 CRUD，列表与最新版本在内存按 semver 排序）。 */
@Mapper
public interface AppPackageMapper extends BaseMapper<AppPackage> {
}
