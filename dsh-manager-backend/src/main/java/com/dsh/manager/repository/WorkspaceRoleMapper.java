package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.WorkspaceRole;
import org.apache.ibatis.annotations.Mapper;

/** 工作台本地角色 Mapper：按 workspace_id + scene_code 精确查询，不跨工作台共享角色。 */
@Mapper
public interface WorkspaceRoleMapper extends BaseMapper<WorkspaceRole> {
}
