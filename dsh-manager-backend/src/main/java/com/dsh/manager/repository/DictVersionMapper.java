package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.DictVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 通用配置全局版本号 Mapper。
 */
@Mapper
public interface DictVersionMapper extends BaseMapper<DictVersion> {

    /**
     * 原子自增并记住本次分配到的版本。
     *
     * <p>用 MySQL 会话级 {@code LAST_INSERT_ID(expr)}：同一事务同一连接内取值，
     * 不受其它节点并发 +1 影响，避免「先 UPDATE 再 SELECT」在并发下拿到别人的版本号。
     */
    @Update("UPDATE tbl_dict_version SET version = LAST_INSERT_ID(version + 1), update_time = NOW() WHERE id = 1")
    int incrementVersion();

    /** 取 incrementVersion() 本次分配到的版本号（必须与自增在同一事务 / 同一连接内调用）。 */
    @Select("SELECT LAST_INSERT_ID()")
    Long lastVersion();
}
