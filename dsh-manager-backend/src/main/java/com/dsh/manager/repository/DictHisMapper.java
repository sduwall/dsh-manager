package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.DictHis;
import org.apache.ibatis.annotations.Mapper;

/**
 * 通用配置行级变更历史 Mapper（tbl_dict_his）。
 */
@Mapper
public interface DictHisMapper extends BaseMapper<DictHis> {
}
