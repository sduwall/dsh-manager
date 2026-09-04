package com.dsh.manager.repository;

import com.dsh.manager.domain.dto.CapabilityInstallUpload;
import com.dsh.manager.domain.dto.CapabilityUsageUpload;
import com.dsh.manager.domain.dto.CapabilityInvokeUpload;
import com.dsh.manager.domain.vo.CapabilityActiveAggVO;
import com.dsh.manager.domain.vo.CapabilityDailyAggVO;
import com.dsh.manager.domain.vo.CapabilityDetailRowVO;
import com.dsh.manager.domain.vo.CapabilityItemBaseVO;
import com.dsh.manager.domain.vo.CapabilityPeriodAggVO;
import com.dsh.manager.domain.vo.CapabilityUseRatioAggVO;
import com.dsh.manager.domain.vo.ClientUsageItemVO;
import com.dsh.manager.domain.vo.DistributionBucketVO;
import com.dsh.manager.domain.vo.TopItemVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 能力生态分析 Mapper（只读分析，无写接口）。
 *
 * <p>趋势 / 环比 / 分布均从 {@code tbl_capability_daily_stat} 与 {@code tbl_capability_item}
 * 聚合得出；租户范围统一通过 {@code tenantCond} 片段以「全局共享('') + 指定租户」口径过滤。
 */
@Mapper
public interface CapabilityMapper {

    /** 能力项数量（有效、类型 + 租户范围内）。 */
    int countItems(@Param("type") String type, @Param("tenantId") String tenantId);

    /** 当前/上一周期 安装·调用·用户 聚合（用于环比）。 */
    CapabilityPeriodAggVO sumDailyRange(@Param("type") String type,
                                        @Param("tenantId") String tenantId,
                                        @Param("start") LocalDate start,
                                        @Param("end") LocalDate end,
                                        @Param("prevStart") LocalDate prevStart,
                                        @Param("prevEnd") LocalDate prevEnd);

    /** 当前/上一周期 活跃能力项数聚合。 */
    CapabilityActiveAggVO activeCountRange(@Param("type") String type,
                                           @Param("tenantId") String tenantId,
                                           @Param("start") LocalDate start,
                                           @Param("end") LocalDate end,
                                           @Param("prevStart") LocalDate prevStart,
                                           @Param("prevEnd") LocalDate prevEnd);

    /** 当前/上一周期 加权安装成功率（按安装次数加权）。 */
    CapabilityUseRatioAggVO weightedUseRatioRange(@Param("type") String type,
                                                  @Param("tenantId") String tenantId,
                                                  @Param("start") LocalDate start,
                                                  @Param("end") LocalDate end,
                                                  @Param("prevStart") LocalDate prevStart,
                                                  @Param("prevEnd") LocalDate prevEnd);

    /** 按日聚合（安装/调用/用户），用于安装趋势、使用趋势、安装分布-趋势模式。 */
    List<CapabilityDailyAggVO> selectDailyTrend(@Param("type") String type,
                                                @Param("tenantId") String tenantId,
                                                @Param("start") LocalDate start,
                                                @Param("end") LocalDate end);

    /** TOP N（按 metric 降序，窗口内累计：invoke_time 受 start/end 过滤）。 */
    List<TopItemVO> selectTop(@Param("type") String type,
                              @Param("tenantId") String tenantId,
                              @Param("name") String name,
                              @Param("metric") String metric,
                              @Param("limit") int limit,
                              @Param("start") LocalDate start,
                              @Param("end") LocalDate end);

    /** 明细分页（窗口内累计，按筛选 start/end 过滤）。 */
    List<CapabilityDetailRowVO> selectDetailPage(@Param("type") String type,
                                                 @Param("tenantId") String tenantId,
                                                 @Param("name") String name,
                                                 @Param("start") LocalDate start,
                                                 @Param("end") LocalDate end,
                                                 @Param("sortBy") String sortBy,
                                                 @Param("sortDir") String sortDir,
                                                 @Param("offset") int offset,
                                                 @Param("size") int size);

    /** 明细计数（仅目录维度，不受时间窗口影响：窗口只过滤聚合值，不改变分页总条数）。 */
    long countDetail(@Param("type") String type,
                     @Param("tenantId") String tenantId,
                     @Param("name") String name);

    /** 单条能力项基础信息（by-name，窗口内累计，口径与 selectDetailPage 一致）。 */
    CapabilityItemBaseVO selectItemByName(@Param("type") String type,
                                          @Param("tenantId") String tenantId,
                                          @Param("name") String name,
                                          @Param("capCode") String capCode,
                                          @Param("start") LocalDate start,
                                          @Param("end") LocalDate end);

    /** 单条能力项每日聚合（by-name 右侧趋势）。 */
    List<CapabilityDailyAggVO> selectItemDaily(@Param("itemId") Long itemId,
                                               @Param("type") String type,
                                               @Param("start") LocalDate start,
                                               @Param("end") LocalDate end);

    /** 本地安装分布（INSTALL_DIST 模式，窗口内安装次数分桶）。 */
    List<DistributionBucketVO> selectInstallDist(@Param("type") String type,
                                                 @Param("start") LocalDate start,
                                                 @Param("end") LocalDate end);

    // ===================== 上传写入（客户端事件） =====================

    /** 目录自动注册（不存在则插入，存在则更新名称/版本/类型）。 */
    void upsertCapabilityInfo(@Param("capCode") String capCode,
                              @Param("capName") String capName,
                              @Param("capKind") String capKind,
                              @Param("capVersion") String capVersion);

    /**
     * 目录自动注册（含 cap_desc）。用于本地能力上传：cap_desc 缺省时保持原值不覆盖。
     */
    void upsertCapabilityInfoWithDesc(@Param("capCode") String capCode,
                                      @Param("capName") String capName,
                                      @Param("capKind") String capKind,
                                      @Param("capVersion") String capVersion,
                                      @Param("capDesc") String capDesc);

    /** 安装/卸载事件入库。 */
    void insertInstallLog(@Param("d") CapabilityInstallUpload d);

    /** 调用事件入库。 */
    void insertInvokeLog(@Param("d") CapabilityInvokeUpload d);

    /** 客户端在用/调用快照 upsert（仅更新对应 flag）。 */
    void upsertClientUsage(@Param("d") CapabilityUsageUpload d,
                           @Param("capCode") String capCode,
                           @Param("capKind") String capKind,
                           @Param("flag") String flag,
                           @Param("capVersion") String capVersion);

    /** 重置某客户端非清单内的 flag（used/called），按 kind 清空对应分表。 */
    void resetClientUsageFlag(@Param("clientId") String clientId,
                              @Param("capCodes") List<String> capCodes,
                              @Param("flag") String flag,
                              @Param("kind") String kind);

    /** 埋点链路维护客户端在用 / 调用快照（显式 value，支持卸载置 0）。 */
    void upsertClientUsageValue(@Param("capCode") String capCode,
                               @Param("capKind") String capKind,
                               @Param("clientId") String clientId,
                               @Param("capVersion") String capVersion,
                               @Param("tenant") String tenant,
                               @Param("userId") String userId,
                               @Param("userName") String userName,
                               @Param("clientIp") String clientIp,
                               @Param("flag") String flag,
                               @Param("value") int value);

    /** 按 clientId 查询当前客户端在用 / 调用快照（UNION 插件 + 技能）。 */
    List<ClientUsageItemVO> selectClientUsage(@Param("clientId") String clientId,
                                              @Param("onlyUsed") boolean onlyUsed);
}
