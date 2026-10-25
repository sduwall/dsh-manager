package com.dsh.manager.repository;

import com.dsh.manager.domain.entity.TrackEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 原始埋点明细 Mapper（只追加 + 按 id 顺序扫描 + 按时间分批清理）。
 *
 * <p>写入用 {@code INSERT IGNORE} 依赖 {@code uk_msg_id} 实现幂等；
 * 读取严格走主键区间（{@code id > lastReadId ORDER BY id LIMIT n}），不会全表扫描。
 */
@Mapper
public interface TrackEventMapper {

    /** 批量写入（INSERT IGNORE，message_id 重复自动跳过），返回实际写入行数。 */
    int batchInsertIgnore(@Param("list") List<TrackEvent> list);

    /** 按位点增量拉取指定事件名的明细（主键区间扫描）。 */
    List<TrackEvent> selectAfterId(@Param("lastReadId") Long lastReadId,
                                   @Param("events") List<String> events,
                                   @Param("size") int size);

    /** 分批删除过期明细，返回删除行数。 */
    int deleteBefore(@Param("threshold") LocalDateTime threshold, @Param("size") int size);
}
