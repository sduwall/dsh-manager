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

    /**
     * 目标范围谓词：与他人无关，只描述「这条通知应不应该给这个读者看」。
     *
     * <p>GROUP 范围按「读者账号是否在该组成员里」判断，管控端和客户端共用同一套规则：
     * 管控端 reader=sub，客户端 reader=clientId 但 sub 取自其登录令牌，
     * 所以同一个人两端的可见范围一致，已读却各记各的。
     */
    String VISIBLE = "(n.expire_time IS NULL OR n.expire_time > NOW()) AND (n.target_type = 'ALL'"
            + "<if test=\"sub != null and sub != ''\"> OR (n.target_type = 'USER' AND n.target_key = #{sub})"
            + " OR (n.target_type = 'GROUP' AND EXISTS (SELECT 1 FROM `tbl_user_group` g"
            + " JOIN `tbl_user_group_member` m ON m.`group_id` = g.`id`"
            + " WHERE g.`group_code` = n.target_key AND m.`sub` = #{sub}))</if>"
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

    /** 管控端读者明细：按账号去重，左连用户表补显示名（账号被删也能看出 sub）。 */
    @Select("""
            SELECT r.`reader` AS reader, r.`read_time` AS readTime,
                   u.`username` AS username, u.`display_name` AS displayName
            FROM `tbl_notice_read` r
            LEFT JOIN `tbl_oidc_user` u ON u.`sub` = r.`reader`
            WHERE r.`notice_id` = #{noticeId} AND r.`reader_type` = 'CONSOLE'
            ORDER BY r.`read_time` DESC
            """)
    List<java.util.Map<String, Object>> listConsoleReaders(@Param("noticeId") Long noticeId);

    /**
     * 客户端读者明细：一条设备一行，左连该设备最近一次会话上报，补「是谁在用」。
     *
     * <p>同一 clientId 可能有多条会话记录（多次登录），只取 report_time 最新的一条，
     * 否则一台机器会被展开成多行，看着像多台设备读过。
     */
    @Select("""
            SELECT r.`reader` AS reader, r.`read_time` AS readTime,
                   s.`user_name` AS userName, s.`department` AS department, s.`user_ip` AS ip,
                   s.`dsh_status` AS dshStatus, s.`last_heartbeat_time` AS lastHeartbeatTime
            FROM `tbl_notice_read` r
            LEFT JOIN (
                SELECT s1.`client_id`, s1.`user_name`, s1.`department`, s1.`user_ip`,
                       s1.`dsh_status`, s1.`last_heartbeat_time`
                FROM `tbl_client_session_report` s1
                JOIN (
                    SELECT `client_id`, MAX(`report_time`) AS mt
                    FROM `tbl_client_session_report`
                    GROUP BY `client_id`
                ) latest ON latest.`client_id` = s1.`client_id` AND latest.mt = s1.`report_time`
            ) s ON s.`client_id` = r.`reader`
            WHERE r.`notice_id` = #{noticeId} AND r.`reader_type` = 'CLIENT'
            ORDER BY r.`read_time` DESC
            """)
    List<java.util.Map<String, Object>> listClientReaders(@Param("noticeId") Long noticeId);
}
