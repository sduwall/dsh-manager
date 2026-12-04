package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.UserGroup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserGroupMapper extends BaseMapper<UserGroup> {

    /** 按组码取分组：通知的 GROUP 范围用组码做 target_key，组码改动不会影响已发布通知的可见性判断以外的地方。 */
    @Select("SELECT * FROM `tbl_user_group` WHERE `group_code` = #{groupCode}")
    UserGroup selectByCode(@Param("groupCode") String groupCode);
}
