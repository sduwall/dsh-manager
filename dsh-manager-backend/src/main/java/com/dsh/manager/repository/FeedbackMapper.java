package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackTimeRange;
import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.vo.FeedbackSummaryVO;
import com.dsh.manager.domain.vo.FeedbackUserVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 意见反馈 Mapper。
 *
 * <p>写入为主、查询为辅：列表排序字段可切（默认 create_time DESC）；
 * 时间筛选由服务端解析为 {@link FeedbackTimeRange} 后下传，避免 SQL 层做字符串时间转换。
 */
@Mapper
public interface FeedbackMapper extends BaseMapper<Feedback> {

    /** 新增反馈，回填自增主键。 */
    int insertFeedback(@Param("e") Feedback entity);

    /**
     * 幂等新增反馈（埋点消费链路）：fingerprint 命中 uk_fingerprint 时静默跳过。
     *
     * @return 实际插入行数，0 表示重复埋点已被忽略
     */
    int insertFeedbackIgnore(@Param("e") Feedback entity);

    /** 按主键查询。 */
    Feedback selectFeedbackById(@Param("id") Long id);

    /** 按幂等键查询（重复提交去重）。 */
    Feedback selectByFingerprint(@Param("fingerprint") String fingerprint);

    /** 反馈列表分页。 */
    List<Feedback> selectFeedbackPage(@Param("c") FeedbackQueryCondition cond,
                              @Param("t") FeedbackTimeRange times,
                              @Param("offset") int offset,
                              @Param("size") int size);

    /** 反馈列表计数。 */
    long countFeedback(@Param("c") FeedbackQueryCondition cond,
               @Param("t") FeedbackTimeRange times);

    /** 统计概览（统计范围与列表筛选一致）。 */
    FeedbackSummaryVO summaryFeedback(@Param("c") FeedbackQueryCondition cond,
                                      @Param("t") FeedbackTimeRange times);

    /** 用户聚合列表（用户会话页左侧）：按 user_id 分组，带反馈数/最近互动时间。 */
    List<FeedbackUserVO> selectFeedbackUsers(@Param("c") FeedbackQueryCondition cond,
                                             @Param("t") FeedbackTimeRange times,
                                             @Param("offset") int offset,
                                             @Param("size") int size);

    /** 用户聚合列表计数。 */
    long countFeedbackUsers(@Param("c") FeedbackQueryCondition cond,
                            @Param("t") FeedbackTimeRange times);

    /** 某用户的全部反馈（会话时间线用，按时间正序，带上限）。 */
    List<Feedback> selectFeedbackByUser(@Param("userId") String userId,
                                        @Param("limit") int limit);

    /** 更新处理状态。 */
    int updateFeedbackStatus(@Param("id") Long id, @Param("status") String status,
                             @Param("updateBy") String updateBy);
}
