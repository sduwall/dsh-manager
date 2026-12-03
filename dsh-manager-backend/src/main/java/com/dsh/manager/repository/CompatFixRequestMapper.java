package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.CompatFixRequest;
import org.apache.ibatis.annotations.Mapper;

/** 版本修正工单（{@code tbl_compat_fix_request}）。 */
@Mapper
public interface CompatFixRequestMapper extends BaseMapper<CompatFixRequest> {
}
