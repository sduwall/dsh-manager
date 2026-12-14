package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.UserGroup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface UserGroupMapper extends BaseMapper<UserGroup> {

    /** 按组码取分组：通知的 GROUP 范围用组码做 target_key，组码改动不会影响已发布通知的可见性判断以外的地方。 */
    @Select("SELECT * FROM `tbl_user_group` WHERE `group_code` = #{groupCode}")
    UserGroup selectByCode(@Param("groupCode") String groupCode);

    /**
     * 某用户（OIDC sub）所属的全部组码。用于按「用户组」维度判定能力可见性，
     * 组关系以管控端分组表为准，不采信客户端自报。
     */
    @Select("SELECT g.`group_code` FROM `tbl_user_group` g "
            + "JOIN `tbl_user_group_member` m ON m.`group_id` = g.`id` "
            + "WHERE m.`sub` = #{sub} ORDER BY g.`group_code`")
    List<String> selectGroupCodesBySub(@Param("sub") String sub);
}
