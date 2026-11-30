package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工作台授权 Mapper。查询用 MyBatis-Plus 条件构造器：
 * 「按主体 + 工作台 id 集合精确取授权行」走 idx_lookup，无 N+1。
 */
@Mapper
public interface WorkspaceGrantMapper extends BaseMapper<WorkspaceGrant> {
}
