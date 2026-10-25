package com.dsh.manager.repository;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 消费位点 Mapper（断点续消费）。
 */
@Mapper
public interface TrackConsumerOffsetMapper {

    /** 读取位点；不存在返回 null。 */
    Long selectOffset(@Param("consumerName") String consumerName);

    /** 位点前进（不存在则插入）。 */
    void upsertOffset(@Param("consumerName") String consumerName, @Param("lastReadId") long lastReadId);
}
