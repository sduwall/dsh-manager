package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.entity.Notice;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** 通知主表访问：查询按 target 维度过滤，已读状态走 {@link NoticeReadMapper}。 */
public interface NoticeMapper extends BaseMapper<Notice> {

    /**
     * 一次查出多条通知的已读数，避免列表 N+1。
     *
     * <p>分开统计两种读者：管控端按账号去重（人），客户端按 clientId 去重（台），
     * 合成一个数会变成「人数 + 台数」，运营看不出到底谁读过。
     */
    @Select("<script>"
            + "SELECT notice_id AS noticeId, "
            + "SUM(CASE WHEN reader_type = 'CONSOLE' THEN 1 ELSE 0 END) AS consoleCnt, "
            + "SUM(CASE WHEN reader_type = 'CLIENT' THEN 1 ELSE 0 END) AS clientCnt "
            + "FROM tbl_notice_read "
            + "WHERE notice_id IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach> "
            + "GROUP BY notice_id"
            + "</script>")
    List<Map<String, Object>> countReads(@Param("ids") List<Long> ids);
}
