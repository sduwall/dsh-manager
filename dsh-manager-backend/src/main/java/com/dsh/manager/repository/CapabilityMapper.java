package com.dsh.manager.repository;

import com.dsh.manager.domain.dto.CapabilityInstallUpload;
import com.dsh.manager.domain.dto.CapabilityUsageUpload;
import com.dsh.manager.domain.dto.CapabilityInvokeUpload;
import com.dsh.manager.domain.vo.CapabilityInstalledAggVO;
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
 * 能力生态分析 Mapper（分析只读 + 客户端事件写入）。
 *
 * <p>趋势 / 环比 / 分布均从 {@code tbl_plugin_* / tbl_skill_*} 事件日志表实时聚合得出。
 *
 * <p><b>时间参数约定</b>：一律传半开区间 {@code [start, endPlus1)}，
 * 需要上一周期时额外传 {@code prevStart}，上一周期 = {@code [prevStart, start)}。
 * SQL 内禁止对时间列使用 {@code DATE()} 等函数包裹，否则索引失效。
 *
 * <p>租户口径统一通过 {@code tenantL / tenantV} 片段以「全局共享('' 或 NULL) + 指定租户」过滤（物理列 tenant_id）。
 */
@Mapper
public interface CapabilityMapper {

    /**
     * 窗口内「安装过」的能力项数：存在用户安装成功即计 1 个（当前周期 + 上一周期）。
     *
     * <p><b>不排除之后卸载的能力项</b>（2026-09-07 口径调整）：卸载发生在安装之后，
     * 不影响「本窗口被安装使用过」这一事实；按 (能力项, 用户) 判定，能力项去重计数。
     */
    CapabilityInstalledAggVO installedItemCountRange(@Param("type") String type,
                                                     @Param("tenantId") String tenantId,
                                                     @Param("name") String name,
                                                     @Param("prevStart") LocalDate prevStart,
                                                     @Param("start") LocalDate start,
                                                     @Param("endPlus1") LocalDate endPlus1);

    /** 当前/上一周期 安装操作次数（ins_op=1，含失败）。 */
    CapabilityPeriodAggVO sumInstallRange(@Param("type") String type,
                                          @Param("tenantId") String tenantId,
                                          @Param("prevStart") LocalDate prevStart,
                                          @Param("start") LocalDate start,
                                          @Param("endPlus1") LocalDate endPlus1);

    /** 当前/上一周期 调用次数（全部调用，含失败，与安装次数口径对称）。 */
    CapabilityPeriodAggVO sumInvokeRange(@Param("type") String type,
                                         @Param("tenantId") String tenantId,
                                         @Param("prevStart") LocalDate prevStart,
                                         @Param("start") LocalDate start,
                                         @Param("endPlus1") LocalDate endPlus1);

    /** 当前/上一周期 安装成功率 %（成功安装 / 安装操作数）。 */
    CapabilityUseRatioAggVO installSuccessRatioRange(@Param("type") String type,
                                                     @Param("tenantId") String tenantId,
                                                     @Param("prevStart") LocalDate prevStart,
                                                     @Param("start") LocalDate start,
                                                     @Param("endPlus1") LocalDate endPlus1);

    /**
     * 按日聚合，用于安装趋势、使用趋势、安装分布-趋势模式。
     *
     * <p>返回两个口径不同的用户数，消费方按图表语义选用，<b>不可互换</b>：
     * <ul>
     *   <li>{@code userCount}：当日调用去重用户数（invoke_log）→「使用趋势」</li>
     *   <li>{@code installUserCount}：当日安装成功去重用户数（install_log, ins_op=1 AND install_status=1）
     *       →「本地安装分布 - 安装趋势」</li>
     * </ul>
     */
    List<CapabilityDailyAggVO> selectDailyTrend(@Param("type") String type,
                                                @Param("tenantId") String tenantId,
                                                @Param("start") LocalDate start,
                                                @Param("endPlus1") LocalDate endPlus1);

    /** TOP N（按 metric 降序，窗口内累计）。 */
    List<TopItemVO> selectTop(@Param("type") String type,
                              @Param("tenantId") String tenantId,
                              @Param("name") String name,
                              @Param("metric") String metric,
                              @Param("limit") int limit,
                              @Param("start") LocalDate start,
                              @Param("endPlus1") LocalDate endPlus1);

    /**
     * 明细分页（窗口内累计，按筛选 start/endPlus1 过滤）。
     *
     * <p>返回安装成功率 {@code useRatio} 与调用成功率 {@code invokeSuccessRatio}，
     * 两者分母不同（安装操作数 / 调用总数），不可互换；窗口内无事件时为 0.0。
     */
    List<CapabilityDetailRowVO> selectDetailPage(@Param("type") String type,
                                                 @Param("tenantId") String tenantId,
                                                 @Param("name") String name,
                                                 @Param("start") LocalDate start,
                                                 @Param("endPlus1") LocalDate endPlus1,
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
                                          @Param("endPlus1") LocalDate endPlus1);

    /** 单条能力项每日聚合（by-name 右侧趋势）。 */
    List<CapabilityDailyAggVO> selectItemDaily(@Param("itemId") Long itemId,
                                               @Param("type") String type,
                                               @Param("start") LocalDate start,
                                               @Param("endPlus1") LocalDate endPlus1);

    /**
     * 本地安装分布：按「用户安装的能力项个数」分桶，返回每个区间的去重用户数。
     *
     * <p>一个用户只落一个桶（桶内用户天然去重）；installCount 为该区间用户的有效安装条目数合计（辅助线）。
     */
    List<DistributionBucketVO> selectInstallDist(@Param("type") String type,
                                                 @Param("tenantId") String tenantId,
                                                 @Param("name") String name,
                                                 @Param("start") LocalDate start,
                                                 @Param("endPlus1") LocalDate endPlus1);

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
                               @Param("tenantId") String tenantId,
                               @Param("userId") String userId,
                               @Param("userName") String userName,
                               @Param("clientIp") String clientIp,
                               @Param("flag") String flag,
                               @Param("value") int value);

    /** 按 clientId 查询当前客户端在用 / 调用快照（UNION 插件 + 技能）。 */
    List<ClientUsageItemVO> selectClientUsage(@Param("clientId") String clientId,
                                              @Param("onlyUsed") boolean onlyUsed);

    /**
     * 租户下拉选项：plugin/skill 四张事件日志表真实出现过的 tenant_id（排除 NULL/空），去重。
     *
     * <p>注意：这里取的是<b>上报时携带且已落库</b>的租户，不是写死列表；数据库没有独立的租户名表，
     * 故下拉的 id 与 name 均用 tenant_id 原值（前端标签即展示 tenant_id）。
     */
    List<String> selectTenantOptions();
}
