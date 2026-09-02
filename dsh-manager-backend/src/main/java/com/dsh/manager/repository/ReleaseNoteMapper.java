package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.dto.ReleaseQueryCondition;
import com.dsh.manager.domain.entity.ReleaseNote;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 版本发布说明 Mapper。
 *
 * <p>所有语句均带 {@code is_enabled = 1} 条件（逻辑删除）；删除走 UPDATE 置 0。
 * 列表查询返回"最多 maxListSize 条"后在内存中按 semver 排序分页——版本数量有限，
 * 这样可保证「列表排序」与「最新版本判定」使用完全一致的规则，集群各实例结果一致。
 */
@Mapper
public interface ReleaseNoteMapper extends BaseMapper<ReleaseNote> {

    /** 新增版本，回填自增主键。 */
    int insertRelease(@Param("e") ReleaseNote entity);

    /** 更新版本内容（标题/日期/Markdown），限定未删除。 */
    int updateRelease(@Param("e") ReleaseNote entity);

    /** 更新状态（发布/下线），限定未删除。 */
    int updateStatus(@Param("id") Long id, @Param("status") String status, @Param("updateBy") String updateBy);

    /** 逻辑删除：置 is_enabled=0（限定当前为 1，防重复删除）。 */
    int logicDeleteById(@Param("id") Long id, @Param("updateBy") String updateBy);

    /** 按主键查询（仅未删除）。 */
    ReleaseNote selectEnabledById(@Param("id") Long id);

    /** 版本号重复计数（编辑时排除自身；未删除范围内）。 */
    long countByVersion(@Param("version") String version, @Param("excludeId") Long excludeId);

    /** 版本列表（带筛选，最多 limit 条，排序在内存按 semver 进行）。 */
    List<ReleaseNote> selectForList(@Param("c") ReleaseQueryCondition cond,
                                    @Param("startTime") LocalDateTime startTime,
                                    @Param("endTime") LocalDateTime endTime,
                                    @Param("limit") int limit);
}
