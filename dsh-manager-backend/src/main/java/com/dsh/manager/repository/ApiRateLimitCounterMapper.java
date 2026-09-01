package com.dsh.manager.repository;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * API 限流计数表 Mapper（DB 降级实现，{@code redis.enabled=false} 时使用）。
 *
 * <p>固定窗口计数：同一 (scopeKey, bucketStart) 通过
 * {@code INSERT ... ON DUPLICATE KEY UPDATE cnt=cnt+1} 原子自增，
 * 再由 {@link #selectCount} 读取当前窗口计数。</p>
 */
@Mapper
public interface ApiRateLimitCounterMapper {

    /** 原子自增当前窗口计数（不存在则插入 1）。 */
    int increment(@Param("scopeKey") String scopeKey,
                  @Param("bucketStart") long bucketStart,
                  @Param("windowSeconds") int windowSeconds);

    /** 读取当前窗口计数。 */
    int selectCount(@Param("scopeKey") String scopeKey,
                    @Param("bucketStart") long bucketStart);

    /** 清理已完全过期的窗口计数（bucketStart + windowSeconds < nowSec - 余量）。 */
    int deleteExpired(@Param("threshold") long threshold);
}
