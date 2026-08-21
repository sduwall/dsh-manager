package com.dsh.manager.repository;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * 分区维护 Mapper：查询分区元信息与执行 DDL。
 *
 * <p>针对明细表 {@code tbl_client_session_report_log} 的按月 RANGE 分区。
 */
@Mapper
public interface PartitionMapper {

    /**
     * 查询指定表的分区信息。
     *
     * @return 每行含 PARTITION_NAME、PARTITION_DESCRIPTION（上界）、TABLE_ROWS、DATA_LENGTH（字节）
     */
    @Select("SELECT PARTITION_NAME, PARTITION_DESCRIPTION, TABLE_ROWS, DATA_LENGTH " +
            "FROM information_schema.PARTITIONS " +
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = #{tableName} " +
            "ORDER BY PARTITION_ORDINAL_POSITION")
    List<Map<String, Object>> selectPartitions(@Param("tableName") String tableName);

    /**
     * 执行 REORGANIZE PARTITION（从 p_max 切出新分区）。
     *
     * @param sql 完整 DDL 语句
     */
    @Update("${sql}")
    int reorganize(@Param("sql") String sql);

    /**
     * 执行 DROP PARTITION。
     *
     * @param sql 完整 DDL 语句
     */
    @Update("${sql}")
    int dropPartition(@Param("sql") String sql);
}
