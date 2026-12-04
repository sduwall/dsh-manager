package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.UserGroupMember;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 分组成员表：(group_id, sub) 复合主键，没有自增 id，所以增删都走显式 SQL。
 */
@Mapper
public interface UserGroupMemberMapper extends BaseMapper<UserGroupMember> {

    @Select("SELECT `sub` FROM `tbl_user_group_member` WHERE `group_id` = #{groupId} ORDER BY `sub`")
    List<String> listSubs(Long groupId);

    /** 按组码取成员 sub：通知按组投递时用，省得先查 group 再查成员。 */
    @Select("SELECT m.`sub` FROM `tbl_user_group_member` m "
            + "JOIN `tbl_user_group` g ON g.`id` = m.`group_id` WHERE g.`group_code` = #{groupCode}")
    List<String> listSubsByGroupCode(@Param("groupCode") String groupCode);

    /** 一次查出所有分组的成员数，避免列表页 N+1。 */
    @Select("SELECT `group_id` AS groupId, COUNT(*) AS cnt FROM `tbl_user_group_member` GROUP BY `group_id`")
    List<Map<String, Object>> countByGroup();

    @Delete("DELETE FROM `tbl_user_group_member` WHERE `group_id` = #{groupId}")
    int deleteByGroup(Long groupId);
}
