package com.dsh.manager.repository;

import com.dsh.manager.domain.dto.CapabilityInstallUpload;
import com.dsh.manager.domain.dto.CapabilityUsageUpload;
import com.dsh.manager.domain.dto.CapabilityInvokeUpload;
import com.dsh.manager.domain.vo.CapabilityInstalledAggVO;
import com.dsh.manager.domain.vo.CapabilityDailyAggVO;
import com.dsh.manager.domain.vo.CapabilityDetailRowVO;
import com.dsh.manager.domain.vo.CapabilityInstallLogVO;
import com.dsh.manager.domain.vo.CapabilityItemBaseVO;
import com.dsh.manager.domain.vo.CapabilityPeriodAggVO;
import com.dsh.manager.domain.vo.CapabilityUseRatioAggVO;
import com.dsh.manager.domain.vo.ClientSummaryVO;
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
                                                     @Param("endPlus1") LocalDate endPlus1,
                                                     @Param("profile") String profile);

    /** 当前/上一周期 安装操作次数（ins_op=1，含失败）。 */
    CapabilityPeriodAggVO sumInstallRange(@Param("type") String type,
                                          @Param("tenantId") String tenantId,
                                          @Param("prevStart") LocalDate prevStart,
                                          @Param("start") LocalDate start,
                                          @Param("endPlus1") LocalDate endPlus1,
                                          @Param("profile") String profile);

    /** 当前/上一周期 调用次数（全部调用，含失败，与安装次数口径对称）。 */
    CapabilityPeriodAggVO sumInvokeRange(@Param("type") String type,
                                         @Param("tenantId") String tenantId,
                                         @Param("prevStart") LocalDate prevStart,
                                         @Param("start") LocalDate start,
                                         @Param("endPlus1") LocalDate endPlus1,
                                         @Param("profile") String profile);

    /** 当前/上一周期 安装成功率 %（成功安装 / 安装操作数）。 */
    CapabilityUseRatioAggVO installSuccessRatioRange(@Param("type") String type,
                                                     @Param("tenantId") String tenantId,
                                                     @Param("prevStart") LocalDate prevStart,
                                                     @Param("start") LocalDate start,
                                                     @Param("endPlus1") LocalDate endPlus1,
                                                     @Param("profile") String profile);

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
                                                @Param("endPlus1") LocalDate endPlus1,
                                                @Param("profile") String profile);

    /** TOP N（按 metric 降序，窗口内累计）。 */
    List<TopItemVO> selectTop(@Param("type") String type,
                              @Param("tenantId") String tenantId,
                              @Param("name") String name,
                              @Param("metric") String metric,
                              @Param("limit") int limit,
                              @Param("start") LocalDate start,
                              @Param("endPlus1") LocalDate endPlus1,
                              @Param("profile") String profile);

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
                                                 @Param("size") int size,
                                                 @Param("profile") String profile);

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
                                          @Param("endPlus1") LocalDate endPlus1,
                                          @Param("profile") String profile);

    /** 单条能力项每日聚合（by-name 右侧趋势）。 */
    List<CapabilityDailyAggVO> selectItemDaily(@Param("itemId") Long itemId,
                                               @Param("type") String type,
                                               @Param("start") LocalDate start,
                                               @Param("endPlus1") LocalDate endPlus1,
                                               @Param("profile") String profile);

    /**
     * 本地安装分布：按「用户安装的能力项个数」分桶，返回每个区间的去重用户数。
     *
     * <p>一个用户只落一个桶（桶内用户天然去重）；installCount 为该区间用户的有效安装条目数合计（辅助线）。
     */
    List<DistributionBucketVO> selectInstallDist(@Param("type") String type,
                                                 @Param("tenantId") String tenantId,
                                                 @Param("name") String name,
                                                 @Param("start") LocalDate start,
                                                 @Param("endPlus1") LocalDate endPlus1,
                                                 @Param("profile") String profile);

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

    /**
     * 重置某客户端非清单内的 flag（used/called），按 kind 清空对应分表。
     * profile 必传：只归零同一 dsh 环境下的行，不能误清该机器其他 Profile 的快照。
     */
    void resetClientUsageFlag(@Param("clientId") String clientId,
                              @Param("profile") String profile,
                              @Param("capCodes") List<String> capCodes,
                              @Param("flag") String flag,
                              @Param("kind") String kind);

    /**
     * 把历史 clientId（MAC 或 dev- 设备 ID）的快照合并到当前 clientId。
     *
     * <p>用 INSERT ... SELECT ... ON DUPLICATE KEY UPDATE 处理唯一键冲突：
     * 同一 (clientId, profile, capCode) 在新旧客户端都存在时只保留一行，
     * 其余只在历史客户端出现的能力则原样迁入，避免「在用能力」断链。
     *
     * @param kind PLUGIN / SKILL，决定写入插件还是技能快照表
     */
    int mergeLegacyClientUsage(@Param("legacyClientId") String legacyClientId,
                               @Param("newClientId") String newClientId,
                               @Param("clientMac") String clientMac,
                               @Param("kind") String kind);

    /** 合并完成后删除历史 MAC clientId 的旧行，避免管控端继续显示成另一台客户端。 */
    int deleteLegacyClientUsage(@Param("legacyClientId") String legacyClientId,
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
                               @Param("profile") String profile,
                               @Param("flag") String flag,
                               @Param("value") int value);

    /**
     * 按 clientId 查询当前客户端在用 / 调用快照（UNION 插件 + 技能）。
     * profile 为 null 时不过滤环境（兼容旧调用）；空串精确匹配「未指定」环境。
     */
    List<ClientUsageItemVO> selectClientUsage(@Param("clientId") String clientId,
                                              @Param("profile") String profile,
                                              @Param("onlyUsed") boolean onlyUsed);

    /**
     * 管控端客户端快照列表：按 client_id + profile 聚合 plugin/skill 两张快照表，带关键字与分页。
     * 管理端低频查询，两张表各 uk_client_cap(client_id, profile, cap_code) 以 client_id 为前导列，
     * 按客户端分组时可走索引扫描；keyword 为后置模糊，命中少量管理端查询，不用于在线链路。
     */
    List<ClientSummaryVO> selectClientSummaries(@Param("keyword") String keyword,
                                                @Param("profile") String profile,
                                                @Param("offset") int offset,
                                                @Param("size") int size);

    /** 客户端快照列表总数（与 selectClientSummaries 同一过滤条件）。 */
    long countClientSummaries(@Param("keyword") String keyword,
                              @Param("profile") String profile);

    /**
     * 安装记录流水（插件 + 技能安装日志 UNION ALL，按 install_time 倒序分页）。
     *
     * <p>与聚合接口不同，这里返回的是原始事件行：{@code installDurationMs} 与
     * {@code registryUrl} 是那一次操作客户端实测/实际命中的值，旧客户端未上报时为 null。
     *
     * <p>{@code type} 为空表示两类合并；{@code action} 为空表示安装+卸载都要；
     * {@code profile} 为 null 表示全部环境（口径同明细页：null=全部，''=未指定）。
     */
    List<CapabilityInstallLogVO> selectInstallLogs(@Param("tenantId") String tenantId,
                                                   @Param("type") String type,
                                                   @Param("keyword") String keyword,
                                                   @Param("action") Integer action,
                                                   @Param("profile") String profile,
                                                   @Param("start") LocalDate start,
                                                   @Param("endPlus1") LocalDate endPlus1,
                                                   @Param("offset") int offset,
                                                   @Param("size") int size);

    /** 安装记录总数（与 selectInstallLogs 完全相同的过滤条件）。 */
    long countInstallLogs(@Param("tenantId") String tenantId,
                          @Param("type") String type,
                          @Param("keyword") String keyword,
                          @Param("action") Integer action,
                          @Param("profile") String profile,
                          @Param("start") LocalDate start,
                          @Param("endPlus1") LocalDate endPlus1);

    /**
     * 租户下拉选项：plugin/skill 四张事件日志表真实出现过的 tenant_id（排除 NULL/空），去重。
     *
     * <p>注意：这里取的是<b>上报时携带且已落库</b>的租户，不是写死列表；数据库没有独立的租户名表，
     * 故下拉的 id 与 name 均用 tenant_id 原值（前端标签即展示 tenant_id）。
     */
    List<String> selectTenantOptions();

    /**
     * 「安装环境」下拉：6 张事实表里真实出现过的 dsh Profile 名，UNION 去重后升序。
     * 空串代表「未指定」（旧客户端 / 未带环境的埋点），由前端渲染成中文标签。
     * 环境数量有限且只在管理端页面加载时拉取一次，不做缓存。
     */
    List<String> selectProfileOptions();
}
