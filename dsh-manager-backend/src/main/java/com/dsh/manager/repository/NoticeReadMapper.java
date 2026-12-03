package com.dsh.manager.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 通知已读状态（{@code tbl_notice_read}）。
 *
 * <p>读者标识（reader）是「谁在看」：管控端用 OIDC sub，桌面客户端用 clientId。
 * 两者分开记已读，同一个人在两端的未读数互不影响。
 */
public interface NoticeReadMapper {

    /** 目标范围谓词：与他人无关，只描述「这条通知应不应该给这个读者看」。 */
    String VISIBLE = "(n.expire_time IS NULL OR n.expire_time > NOW()) AND (n.target_type = 'ALL'"
            + "<if test=\"sub != null and sub != ''\"> OR (n.target_type = 'USER' AND n.target_key = #{sub})</if>"
            + "<if test=\"clientId != null and clientId != ''\"> OR (n.target_type = 'CLIENT' AND n.target_key = #{clientId})</if>"
            + ")";

    @Select("<script>SELECT COUNT(*) FROM tbl_notice n WHERE " + VISIBLE
            + " AND NOT EXISTS (SELECT 1 FROM tbl_notice_read r WHERE r.notice_id = n.id AND r.reader = #{reader})"
            + "</script>")
    long countUnread(@Param("reader") String reader,
                     @Param("sub") String sub,
                     @Param("clientId") String clientId);

    @Select("<script>SELECT notice_id FROM tbl_notice_read WHERE reader = #{reader} AND notice_id IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    List<Long> listReadIds(@Param("reader") String reader, @Param("ids") List<Long> ids);

    @Insert("INSERT IGNORE INTO tbl_notice_read (notice_id, reader, reader_type) "
            + "VALUES (#{noticeId}, #{reader}, #{readerType})")
    int markRead(@Param("noticeId") Long noticeId,
                 @Param("reader") String reader,
                 @Param("readerType") String readerType);

    @Insert("<script>INSERT IGNORE INTO tbl_notice_read (notice_id, reader, reader_type) "
            + "SELECT n.id, #{reader}, #{readerType} FROM tbl_notice n WHERE " + VISIBLE + "</script>")
    int markAllRead(@Param("reader") String reader,
                    @Param("readerType") String readerType,
                    @Param("sub") String sub,
                    @Param("clientId") String clientId);
}
