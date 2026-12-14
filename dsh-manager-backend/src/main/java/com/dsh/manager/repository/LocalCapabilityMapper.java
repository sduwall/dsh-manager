package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.LocalCapability;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 本地插件/技能 Mapper。
 *
 * <p>共享可见性判定要用到「当前用户属于哪些人员分组」，分组表不在本模块，
 * 这里用一条只读 SQL 取编码，避免为此引入分组 Mapper 的循环依赖。
 */
@Mapper
public interface LocalCapabilityMapper extends BaseMapper<LocalCapability> {

    /** 当前用户（OIDC sub）所属的人员分组编码。 */
    @Select("SELECT g.group_code FROM tbl_user_group g "
            + "JOIN tbl_user_group_member m ON m.group_id = g.id WHERE m.sub = #{sub}")
    List<String> selectGroupCodesBySub(@Param("sub") String sub);
}
