package com.dsh.manager.repository;

import com.dsh.manager.domain.vo.CapabilityActiveAggVO;
import com.dsh.manager.domain.vo.CapabilityDailyAggVO;
import com.dsh.manager.domain.vo.CapabilityDetailRowVO;
import com.dsh.manager.domain.vo.CapabilityItemBaseVO;
import com.dsh.manager.domain.vo.CapabilityPeriodAggVO;
import com.dsh.manager.domain.vo.CapabilityUseRatioAggVO;
import com.dsh.manager.domain.vo.DistributionBucketVO;
import com.dsh.manager.domain.vo.TopItemVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 技能/插件看板「埋点预聚合数据源」Mapper（{@code dsh.track.dashboard-source=TRACK} 时生效）。
 *
 * <p>读侧只查 {@code tbl_cap_dashboard} 与 {@code tbl_cap_user_dashboard}，
 * 不触碰原始明细 {@code tbl_track_events}，杜绝 JSON 聚合与全表扫描；
 * 写侧供消费任务按维度唯一索引 upsert 累加。
 *
 * <p>口径与 {@link CapabilityMapper}（LEGACY 数据源）保持一致：
 * 「调用次数/使用用户」只统计成功调用（对应 {@code invoke_success}），
 * 「安装次数」不过滤安装结果（对应 {@code install_count}）。
 */
@Mapper
public interface CapabilityTrackMapper {

    // ===================== 消费任务写入（按维度 upsert 累加） =====================

    /** 按「日+类型+编码+租户」累加聚合指标。 */
    void upsertDaily(@Param("statDate") LocalDate statDate,
                     @Param("capKind") String capKind,
                     @Param("capCode") String capCode,
                     @Param("capName") String capName,
                     @Param("tenantId") String tenantId,
                     @Param("tenantName") String tenantName,
                     @Param("installCount") long installCount,
                     @Param("installSuccess") long installSuccess,
                     @Param("uninstallCount") long uninstallCount,
                     @Param("invokeCount") long invokeCount,
                     @Param("invokeSuccess") long invokeSuccess,
                     @Param("durationSumMs") long durationSumMs);

    /** 按「日+类型+编码+租户+用户」落明细行，看板侧 COUNT(*) 即去重用户数。 */
    void upsertUser(@Param("statDate") LocalDate statDate,
                    @Param("capKind") String capKind,
                    @Param("capCode") String capCode,
                    @Param("tenantId") String tenantId,
                    @Param("userKey") String userKey,
                    @Param("invokeCount") long invokeCount);

    // ===================== 看板只读查询 =====================

    /** 能力项数量（预聚合表中出现过的 cap_code 去重数）。 */
    int countItems(@Param("type") String type, @Param("tenantId") String tenantId);

    /** 当前/上一周期 安装·调用·用户 聚合。 */
    CapabilityPeriodAggVO sumDailyRange(@Param("type") String type,
                                        @Param("tenantId") String tenantId,
                                        @Param("start") LocalDate start,
                                        @Param("end") LocalDate end,
                                        @Param("prevStart") LocalDate prevStart,
                                        @Param("prevEnd") LocalDate prevEnd);

    /** 当前/上一周期 活跃能力项数。 */
    CapabilityActiveAggVO activeCountRange(@Param("type") String type,
                                           @Param("tenantId") String tenantId,
                                           @Param("start") LocalDate start,
                                           @Param("end") LocalDate end,
                                           @Param("prevStart") LocalDate prevStart,
                                           @Param("prevEnd") LocalDate prevEnd);

    /** 当前/上一周期 安装成功率。 */
    CapabilityUseRatioAggVO weightedUseRatioRange(@Param("type") String type,
                                                  @Param("tenantId") String tenantId,
                                                  @Param("start") LocalDate start,
                                                  @Param("end") LocalDate end,
                                                  @Param("prevStart") LocalDate prevStart,
                                                  @Param("prevEnd") LocalDate prevEnd);

    /** 按日聚合（安装/调用/用户）。 */
    List<CapabilityDailyAggVO> selectDailyTrend(@Param("type") String type,
                                                @Param("tenantId") String tenantId,
                                                @Param("start") LocalDate start,
                                                @Param("end") LocalDate end);

    /** TOP N（按 metric 降序）。 */
    List<TopItemVO> selectTop(@Param("type") String type,
                              @Param("tenantId") String tenantId,
                              @Param("name") String name,
                              @Param("metric") String metric,
                              @Param("limit") int limit);

    /** 明细分页。 */
    List<CapabilityDetailRowVO> selectDetailPage(@Param("type") String type,
                                                 @Param("tenantId") String tenantId,
                                                 @Param("name") String name,
                                                 @Param("sortBy") String sortBy,
                                                 @Param("sortDir") String sortDir,
                                                 @Param("offset") int offset,
                                                 @Param("size") int size);

    /** 明细计数。 */
    long countDetail(@Param("type") String type,
                     @Param("tenantId") String tenantId,
                     @Param("name") String name);

    /** 单条能力项基础信息（by-name）。 */
    CapabilityItemBaseVO selectItemByName(@Param("type") String type,
                                          @Param("tenantId") String tenantId,
                                          @Param("name") String name);

    /** 单条能力项每日聚合（预聚合表无能力目录，故按名称定位）。 */
    List<CapabilityDailyAggVO> selectItemDaily(@Param("type") String type,
                                               @Param("tenantId") String tenantId,
                                               @Param("name") String name,
                                               @Param("start") LocalDate start,
                                               @Param("end") LocalDate end);

    /** 本地安装分布（按累计成功安装次数分桶）。 */
    List<DistributionBucketVO> selectInstallDist(@Param("type") String type);
}
