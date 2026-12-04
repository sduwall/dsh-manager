package com.dsh.manager.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.dsh.manager.domain.dto.ExceptionQueryCondition;
import com.dsh.manager.domain.dto.OnlineQueryCondition;
import com.dsh.manager.domain.dto.VersionStatsCondition;
import com.dsh.manager.domain.entity.ClientSessionReport;
import com.dsh.manager.domain.vo.OnlineSummaryVO;
import com.dsh.manager.domain.vo.VersionStatVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 会话主表 Mapper。
 *
 * <p>upsert 走 {@code INSERT ... ON DUPLICATE KEY UPDATE}（命中 {@code uk_client_login}）；
 * HEARTBEAT/CLOSE 走 UPDATE by {@code client_id + login_time}。
 */
@Mapper
public interface ClientSessionReportMapper extends BaseMapper<ClientSessionReport> {

    /** LOGIN 上报：插入或更新基本信息，status=ONLINE。 */
    int upsertOnLogin(@Param("e") ClientSessionReport entity);

    /** HEARTBEAT 上报：更新 online_duration/last_heartbeat_time，IP 漂移刷新；并补更新身份字段（首次写入优先）。 */
    int updateOnHeartbeat(@Param("clientId") String clientId,
                          @Param("loginTime") LocalDateTime loginTime,
                          @Param("onlineDuration") Long onlineDuration,
                          @Param("reportTime") LocalDateTime reportTime,
                          @Param("userIp") String userIp,
                          @Param("clientVersion") String clientVersion,
                          @Param("userId") String userId,
                          @Param("userName") String userName,
                          @Param("department") String department,
                          @Param("tenantId") String tenantId);

    /** CLOSE 上报：更新 close_time/online_duration/exception_info，status=CLOSED；并补更新身份字段（首次写入优先）。 */
    int updateOnClose(@Param("clientId") String clientId,
                      @Param("loginTime") LocalDateTime loginTime,
                      @Param("closeTime") LocalDateTime closeTime,
                      @Param("onlineDuration") Long onlineDuration,
                      @Param("exceptionInfo") String exceptionInfo,
                      @Param("userIp") String userIp,
                      @Param("reportTime") LocalDateTime reportTime,
                      @Param("userId") String userId,
                      @Param("userName") String userName,
                      @Param("department") String department,
                      @Param("tenantId") String tenantId);

    /**
     * 结束会话：置 status 为 TIMEOUT 或 SUPERSEDED，close_time=last_heartbeat_time；
     * 限定 ONLINE 防重复（超时调度与登录收敛可能竞态）。
     */
    int updateEndedById(@Param("id") Long id,
                        @Param("status") String status,
                        @Param("closeTime") LocalDateTime closeTime,
                        @Param("onlineDuration") Long onlineDuration);

    /** 按 clientId + loginTime 查询会话（命中 uk_client_login）。 */
    ClientSessionReport selectByClientLogin(@Param("clientId") String clientId,
                                            @Param("loginTime") LocalDateTime loginTime);

    /**
     * 组内成员用过的设备：按组投递通知时，除了给每个人的 {@code notices:u:<sub>} 推一份，
     * 还要给他们登录过的设备推 {@code notices:c:<clientId>}，否则客户端只能等 5 分钟轮询。
     */
    @Select("<script>SELECT DISTINCT s.`client_id` FROM `tbl_client_session_report` s "
            + "WHERE s.`user_id` IN "
            + "<foreach collection='subs' item='item' open='(' separator=',' close=')'>#{item}</foreach>"
            + "</script>")
    List<String> listClientIdsBySubs(@Param("subs") List<String> subs);

    /**
     * 查询同一 clientId 下除本次 loginTime 外的其他 ONLINE 会话（命中 idx_client_id）。
     *
     * <p>用于 LOGIN 时收敛"同一客户端换 loginTime 重复登录导致多条 ONLINE"的残留会话。
     */
    List<ClientSessionReport> selectOtherOnlineSessions(@Param("clientId") String clientId,
                                                        @Param("loginTime") LocalDateTime loginTime);

    /** 超时检测：查询 status=ONLINE 且 last_heartbeat_time < threshold 的会话（命中 idx_status_heartbeat）。 */
    java.util.List<ClientSessionReport> selectTimeoutSessions(@Param("threshold") LocalDateTime threshold);

    /** 实时在线列表：status=ONLINE + 多维筛选，分页（ORDER BY last_heartbeat_time DESC）。 */
    List<ClientSessionReport> selectOnlinePage(@Param("c") OnlineQueryCondition cond,
                                               @Param("offset") int offset,
                                               @Param("size") int size);

    /** 在线会话计数（DB 路径，Redis 关闭时使用；带筛选条件）。 */
    long countOnline(@Param("c") OnlineQueryCondition cond);

    /** 在线会话总数（无筛选，DB 路径）。 */
    long countOnlineTotal();

    /** 在线聚合：按租户/部门/版本分组统计（status=ONLINE），column 白名单校验。 */
    List<OnlineSummaryVO.KeyCount> groupOnlineBy(@Param("column") String column);

    /**
     * 版本分布·装机口径：每台设备取窗口内最后一次登录的版本，再按版本聚合设备数。
     *
     * <p>用 derived table 先按 client_id 收敛到最新一条会话（命中 uk_client_login），
     * 避免同一设备多次重启被重复计数。返回 deviceCount/onlineCount/sessionCount。
     */
    List<VersionStatVO> selectDeviceVersionStats(@Param("c") VersionStatsCondition cond);

    /**
     * 版本分布·流量口径：窗口内各版本的会话次数与去重设备数（不去重会话）。
     *
     * <p>作为辅助指标，与装机口径分开查询，防止两种量纲混在同一条 SQL 里互相污染。
     */
    List<VersionStatVO> selectSessionVersionStats(@Param("c") VersionStatsCondition cond);

    /** 异常会话列表：status=TIMEOUT 或 exception_info IS NOT NULL，分页（ORDER BY login_time DESC）。 */
    List<ClientSessionReport> selectExceptionPage(@Param("c") ExceptionQueryCondition cond,
                                                  @Param("offset") int offset,
                                                  @Param("size") int size);

    /** 异常会话计数。 */
    long countExceptions(@Param("c") ExceptionQueryCondition cond);
}
