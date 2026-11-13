package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.AppPackageDownloadLog;
import org.apache.ibatis.annotations.Mapper;

/** 客户端安装包下载记录 Mapper（追加写入 + 最近 N 条查询，单表 CRUD）。 */
@Mapper
public interface AppPackageDownloadLogMapper extends BaseMapper<AppPackageDownloadLog> {
}
