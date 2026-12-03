package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.WorkspaceRoleMember;
import org.apache.ibatis.annotations.Mapper;

/** 工作台角色成员 Mapper：按 role_id 或 user_sub 批量查询，无 N+1。 */
@Mapper
public interface WorkspaceRoleMemberMapper extends BaseMapper<WorkspaceRoleMember> {
}
