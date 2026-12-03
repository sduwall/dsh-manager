package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.MonitorNode;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 依赖节点清单：管理端读全量，体检只读启用的。 */
@Mapper
public interface MonitorNodeMapper extends BaseMapper<MonitorNode> {

    @Select("SELECT * FROM `tbl_monitor_node` ORDER BY `node_type`, `sort_order`, `id`")
    List<MonitorNode> selectAllOrdered();

    @Select("SELECT * FROM `tbl_monitor_node` WHERE `enabled` = 1 ORDER BY `node_type`, `sort_order`, `id`")
    List<MonitorNode> selectEnabledOrdered();
}
