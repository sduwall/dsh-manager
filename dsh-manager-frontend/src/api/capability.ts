/**
 * 能力生态分析（插件 / 技能）· 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/capability
 * 下列接口由前端 axios + /api 代理转发到真实后端（本地 dev 由 vite server.proxy 转发，
 * 后端地址可用 VITE_PROXY_TARGET 覆盖）。
 *
 * 注：后端未就绪期曾用 vite 中间件 mock 数据，现已整体下线（2026-09-02），
 * 契约以 CapabilityController 实际返回为准。
 *
 * 契约同步来源：requirements/20260901_capability_analysis.md
 */
import { get } from './request'
import type {
  CapabilityDetailResult,
  CapabilityDetailRow,
  CapabilityDetailInfo,
  CapabilityOverview,
  DistributionBucket,
  TopItem,
  TrendItem,
} from '@/types/api'

/** 通用筛选参数：同时复用于分析总览与明细页 */
export interface CapabilityFilterParams {
  /** 插件 / 技能 */
  type: 'PLUGIN' | 'SKILL'
  /** 开始时间（yyyy-MM-dd HH:mm:ss，可选） */
  startTime?: string
  /** 结束时间（yyyy-MM-dd HH:mm:ss，可选） */
  endTime?: string
  /** 时间快捷档：7 / 30 / 90 天（与 startTime/endTime 二选一） */
  rangeDays?: 7 | 30 | 90
  /** 租户范围 ID（前端从下拉选择，可选） */
  tenantId?: string
  /** 插件/技能名称模糊查询（可选） */
  name?: string
  /** 能力编码精确匹配（可选）；与 name 同给时用于区分同名能力项 */
  capCode?: string
}

/** TOP10 排序依据 */
export type TopMetric = 'invokeCount' | 'userCount'

/** 安装趋势中的折线指标 */
export type InstallTrendMetric = 'installGrowth' | 'installCount'

/** 本地安装分布的切换维度 */
export type DistributionMetric = 'INSTALL_DIST' | 'INSTALL_TREND'

/** 安装分布响应 */
export interface DistributionResult {
  metric: DistributionMetric
  buckets: DistributionBucket[]
}

/** 安装趋势响应 */
export interface InstallTrendResult {
  metric: InstallTrendMetric
  items: TrendItem[]
}

/** 使用趋势响应 */
export interface InvokeTrendResult {
  items: TrendItem[]
}

/** TOP10 响应 */
export interface TopResult {
  metric: TopMetric
  items: TopItem[]
}

/**
 * GET /api/v1/capability/overview
 * 返回 4 块指标卡数据
 */
export function getCapabilityOverview(
  params: CapabilityFilterParams,
): Promise<CapabilityOverview> {
  return get<CapabilityOverview>('/v1/capability/overview', { params })
}

/**
 * GET /api/v1/capability/top
 * @param metric invokeCount 调用次数 / userCount 使用用户数
 */
export function getCapabilityTop(params: CapabilityFilterParams, metric: TopMetric): Promise<TopResult> {
  return get<TopResult>('/v1/capability/top', { params: { ...params, metric } })
}

/**
 * GET /api/v1/capability/trend/install
 * 安装趋势：柱（数量）+ 折线（环比增长率）
 */
export function getCapabilityInstallTrend(
  params: CapabilityFilterParams,
  metric: InstallTrendMetric = 'installGrowth',
): Promise<InstallTrendResult> {
  return get<InstallTrendResult>('/v1/capability/trend/install', {
    params: { ...params, metric },
  })
}

/**
 * GET /api/v1/capability/trend/invoke
 * 使用趋势：双 Y 轴折线图（调用次数 + 使用用户数）
 */
export function getCapabilityInvokeTrend(
  params: CapabilityFilterParams,
): Promise<InvokeTrendResult> {
  return get<InvokeTrendResult>('/v1/capability/trend/invoke', { params })
}

/**
 * GET /api/v1/capability/distribution
 * 本地安装分布 / 安装趋势切换
 */
export function getCapabilityDistribution(
  params: CapabilityFilterParams,
  metric: DistributionMetric = 'INSTALL_DIST',
): Promise<DistributionResult> {
  return get<DistributionResult>('/v1/capability/distribution', {
    params: { ...params, metric },
  })
}

/**
 * GET /api/v1/capability/detail
 * 明细页（独立筛选与分页）
 */
export interface CapabilityDetailQuery extends CapabilityFilterParams {
  page: number
  size: number
  /** 明细页可排序列（与表格列一致）：调用次数 / 使用用户 / 安装成功率 / 调用成功率 / 名称 */
  sortBy?: 'invokeCount' | 'userCount' | 'useRatio' | 'invokeSuccessRatio' | 'name'
  /** 排序方向：asc 升序 / desc 降序；后端对非法值回退 desc */
  sortDir?: 'asc' | 'desc'
}

export function getCapabilityDetail(params: CapabilityDetailQuery): Promise<CapabilityDetailResult> {
  return get<CapabilityDetailResult>('/v1/capability/detail', { params })
}

/**
 * GET /api/v1/capability/detail/by-name
 * 主-从布局右侧：获取单个插件/技能的完整明细（含每日趋势）
 *  - 后端实现要求：根据 type + name 返回对应数据，含近 N 日每日数据；
 *  - 用于明细页右侧详情面板。
 *  - 与左侧 detail 接口共用同一时间窗口口径（rangeDays / startTime / endTime），
 *    调整任一筛选条件后两侧数字应同时刷新为窗口内累计。
 */
export function getCapabilityDetailByName(
  params: Pick<CapabilityFilterParams, 'type' | 'name' | 'capCode' | 'rangeDays' | 'startTime' | 'endTime' | 'tenantId'>,
): Promise<CapabilityDetailInfo> {
  return get<CapabilityDetailInfo>('/v1/capability/detail/by-name', { params })
}

/** 明细页所有可租户选项（用于顶部下拉） */
export function listCapabilityTenants(): Promise<{ list: { id: string; name: string }[] }> {
  return get<{ list: { id: string; name: string }[] }>('/v1/capability/tenants')
}

/** 类型守卫：明细页行是否具备合法 type */
export function isCapabilityRow(row: unknown): row is CapabilityDetailRow {
  return typeof row === 'object' && row !== null && 'name' in (row as Record<string, unknown>)
}
