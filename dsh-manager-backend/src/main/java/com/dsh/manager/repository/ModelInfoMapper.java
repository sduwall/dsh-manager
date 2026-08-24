package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.dto.ModelQueryCondition;
import com.dsh.manager.domain.entity.ModelInfo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 模型信息 Mapper。
 *
 * <p>所有语句均带 {@code is_enabled = 1} 条件（逻辑删除）；删除走 UPDATE 置 0。
 */
@Mapper
public interface ModelInfoMapper extends BaseMapper<ModelInfo> {

    /** 新增模型（is_enabled=1），回填自增主键。 */
    int insertModel(@Param("e") ModelInfo entity);

    /** 更新模型（限定 is_enabled=1）。 */
    int updateModel(@Param("e") ModelInfo entity);

    /** 逻辑删除：置 is_enabled=0（限定当前为 1，防重复删除）。 */
    int logicDeleteById(@Param("id") Long id, @Param("updateBy") String updateBy);

    /** 按主键查询（仅未删除）。 */
    ModelInfo selectEnabledById(@Param("id") Long id);

    /** 模型列表分页（仅未删除，ORDER BY create_time DESC）。 */
    List<ModelInfo> selectModelPage(@Param("c") ModelQueryCondition cond,
                                    @Param("offset") int offset,
                                    @Param("size") int size);

    /** 模型列表计数（仅未删除）。 */
    long countModels(@Param("c") ModelQueryCondition cond);

    /**
     * 显示模型 ID 重复计数（仅未删除）；编辑时通过 excludeId 排除自身。
     *
     * @param excludeId 需排除的主键，新增时传 null
     */
    long countByDisplayModelId(@Param("displayModelId") String displayModelId,
                               @Param("excludeId") Long excludeId);
}
