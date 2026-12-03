package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.CompatFixReporter;
import org.apache.ibatis.annotations.Mapper;

/** 版本修正工单的设备上报明细。 */
@Mapper
public interface CompatFixReporterMapper extends BaseMapper<CompatFixReporter> {
}
