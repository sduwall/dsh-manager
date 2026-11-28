package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.FeedbackAttachment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 反馈截图附件 Mapper。批量按 feedback_id 取附件，详情一次查询避免 N+1。 */
@Mapper
public interface FeedbackAttachmentMapper extends BaseMapper<FeedbackAttachment> {

    /** 按多个反馈 ID 批量取附件（详情/列表用）。 */
    List<FeedbackAttachment> selectByFeedbackIds(@Param("ids") List<Long> ids);

    /** 按单个反馈 ID 取附件。 */
    List<FeedbackAttachment> selectByFeedbackId(@Param("feedbackId") Long feedbackId);

    /** 批量统计各反馈附件数：key=feedbackId, value=count。 */
    List<Map<String, Object>> countByFeedbackIds(@Param("ids") List<Long> ids);
}
