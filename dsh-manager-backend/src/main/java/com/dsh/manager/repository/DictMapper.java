package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.DictItem;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 通用配置字典 Mapper（MyBatis-Plus）。
 */
@Mapper
public interface DictMapper extends BaseMapper<DictItem> {

    /**
     * 幂等补种配置行：按 dict_type_code 判断有效行是否已存在，缺才插。
     *
     * <p>用 {@code NOT EXISTS} 而非 {@code INSERT IGNORE}：tbl_dict 的 11 列结构不变，
     * dict_type_code 只是普通索引、没有唯一键，IGNORE 无法去重；多节点同时启动也不会重复插。
     * 已存在的行（含运营在管控端改过的值）绝不覆盖。
     */
    @Insert("INSERT INTO tbl_dict (dict_type_code, dict_value, dict_type_name, crt_usr, "
            + "create_time, update_time, deleted) "
            + "SELECT #{code}, #{value}, #{block}, 'system', NOW(), NOW(), 0 FROM DUAL "
            + "WHERE NOT EXISTS (SELECT 1 FROM tbl_dict "
            + "                 WHERE dict_type_code = #{code} AND deleted = 0)")
    int insertIfAbsent(@Param("code") String code,
                       @Param("value") String value,
                       @Param("block") String block);
}
