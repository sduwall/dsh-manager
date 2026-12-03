package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.CompatFixEvent;
import org.apache.ibatis.annotations.Mapper;

/** 版本修正工单的状态流转轨迹（{@code tbl_compat_fix_event}）。 */
@Mapper
public interface CompatFixEventMapper extends BaseMapper<CompatFixEvent> {
}
