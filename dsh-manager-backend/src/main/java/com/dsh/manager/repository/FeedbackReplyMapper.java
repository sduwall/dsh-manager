package com.dsh.manager.repository;

import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackTimeRange;
import com.dsh.manager.domain.entity.FeedbackReply;
import com.dsh.manager.domain.vo.FeedbackReplyCountVO;
import com.dsh.manager.domain.vo.FeedbackReplyRowVO;
import com.dsh.manager.domain.vo.FeedbackUserReplyCountVO;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 反馈对话流 Mapper。
 */
@Mapper
public interface FeedbackReplyMapper {

    /** 新增一条对话消息，回填自增主键。 */
    int insertReply(@Param("e") FeedbackReply entity);

    /** 按反馈拉取全量消息（create_time ASC, id ASC，即聊天记录顺序）。 */
    List<FeedbackReply> selectByFeedbackId(@Param("feedbackId") Long feedbackId);

    /** 按多个反馈批量拉取消息（会话时间线用，一次查询避免 N+1）。 */
    List<FeedbackReply> selectByFeedbackIds(@Param("ids") List<Long> ids);

    /**
     * 批量统计多个反馈的回复数（列表页避免 N+1）。
     *
     * @return key=feedbackId, value=聚合行；无回复的反馈不在结果中
     */
    @MapKey("feedbackId")
    Map<Long, FeedbackReplyCountVO> countByFeedbackIds(@Param("ids") List<Long> ids);

    /**
     * 批量统计多个用户的回复数（用户会话页左侧列表用）。
     *
     * @return key=userId, value=聚合行；无回复的用户不在结果中
     */
    @MapKey("userId")
    Map<String, FeedbackUserReplyCountVO> countRepliesByUserIds(@Param("ids") List<String> ids);

    /** 回复流水分页：每条消息带出所属反馈摘要（JOIN 一次查询）。 */
    List<FeedbackReplyRowVO> selectReplyFlow(@Param("c") FeedbackQueryCondition cond,
                                             @Param("t") FeedbackTimeRange times,
                                             @Param("offset") int offset,
                                             @Param("size") int size);

    /** 回复流水计数（与 selectReplyFlow 同筛选口径）。 */
    long countReplyFlow(@Param("c") FeedbackQueryCondition cond,
                        @Param("t") FeedbackTimeRange times);
}
