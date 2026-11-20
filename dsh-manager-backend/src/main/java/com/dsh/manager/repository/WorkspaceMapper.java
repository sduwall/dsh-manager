package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.Workspace;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工作台目录 Mapper。
 *
 * <p>只读写 {@code tbl_workspace}，用 MyBatis-Plus 的条件构造器即可，
 * 无需手写 XML。
 */
@Mapper
public interface WorkspaceMapper extends BaseMapper<Workspace> {
}
