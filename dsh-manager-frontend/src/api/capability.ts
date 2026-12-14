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
  /**
   * 安装环境 / dsh Profile（可选）。
   * 不传 = 全部（默认，后端统计口径与改造前完全一致）；
   * 空串 = 只看「未指定」；具体值（如 web）= 只统计该环境的安装与调用。
   */
  profile?: string
}

/**
 * 「全部环境」哨兵值：下拉里用它代表不传 profile。
 * 不能复用空串，因为空串在后端有明确含义 —— 精确匹配「未指定」环境。
 */
export const ALL_PROFILES = '__ALL__'

export interface ProfileOption {
  value: string
  label: string
}

/** GET /api/v1/capability/profiles — 6 张事实表里真实出现过的环境（含空串「未指定」）。 */
export function listCapabilityProfiles(): Promise<string[]> {
  return get<string[]>('/v1/capability/profiles')
}

/** 把后端原始环境值转成下拉选项：首项固定「全部环境」，空串显示「未指定」。 */
export function toProfileOptions(values: string[] | null | undefined): ProfileOption[] {
  return [
    { value: ALL_PROFILES, label: '全部环境' },
    ...(values ?? []).map((v) => ({ value: v, label: v.trim() ? v : '未指定' })),
  ]
}

/** 清单行 / 图表标题里的环境文案。 */
export function profileLabel(value: string | null | undefined): string {
  if (value == null || value === ALL_PROFILES) return '全部环境'
  return value.trim() ? value : '未指定'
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

/** 客户端快照：某台客户端当前在用 / 调用的能力项（插件 + 技能 UNION）。 */
export interface ClientUsageItem {
  capCode: string
  capKind: 'PLUGIN' | 'SKILL'
  /** 能力名称来自目录表，目录未登记时为 null */
  capName: string | null
  capVersion: string | null
  /** 该快照所属的 dsh 环境；旧版后端未返回时为 undefined，前端回退到所选客户端行 */
  profile?: string | null
  /** 上报该快照的用户 ID / 名称；旧版后端未返回时同样回退 */
  userId?: string | null
  userName?: string | null
  /** 客户端 MAC 地址（辅助信息，可能为空） */
  clientMac?: string | null
  isUsed: number
  isCalled: number
  lastActiveTime: string | null
}

/** 客户端快照：上报过快照的客户端汇总行（按 clientId + profile 分行）。 */
export interface ClientSummary {
  /** 客户端标识：优先物理网卡 MAC，取不到时回退持久化设备 ID */
  clientId: string
  /** 客户端 MAC 地址（仅辅助展示，不参与分组唯一键） */
  clientMac?: string | null
  clientIp: string | null
  /** dsh 环境 / Profile 名；空串为「未指定」（旧客户端或未带环境的埋点） */
  profile: string | null
  /** 上报时携带的用户 ID / 名称，旧数据可能为 null */
  userId: string | null
  userName: string | null
  usedCount: number
  calledCount: number
  lastActiveTime: string | null
}

export interface ClientSummaryPage {
  list: ClientSummary[]
  total: number
  page: number
  size: number
}

/** GET /api/v1/capability/client/list — 客户端分页列表（按最近活跃倒序）。 */
export function listCapabilityClients(params: {
  keyword?: string
  /** 不传 = 全部环境；空串 = 只看「未指定」；具体值 = 精确筛选 */
  profile?: string
  page: number
  size: number
}): Promise<ClientSummaryPage> {
  return get<ClientSummaryPage>('/v1/capability/client/list', { params })
}

/**
 * GET /api/v1/capability/client/usage — 某客户端的能力清单（插件 + 技能）。
 * profile 传空串表示精确查「未指定」环境；不传则后端不过滤环境（兼容旧调用）。
 */
export function getCapabilityClientUsage(
  clientId: string,
  onlyUsed = false,
  profile?: string,
): Promise<ClientUsageItem[]> {
  return get<ClientUsageItem[]>('/v1/capability/client/usage', {
    params: { clientId, onlyUsed, ...(profile !== undefined ? { profile } : {}) },
  })
}

/** 安装记录：一行 = 客户端上报的一次安装/卸载操作（插件与技能合并）。 */
export interface InstallLogRow {
  id: number
  capKind: 'PLUGIN' | 'SKILL'
  capCode: string
  /** 客户端上报的展示名；旧数据为 null，前端回退展示 capCode */
  capName: string | null
  capVersion: string | null
  /** LOCAL 本机安装 / CATALOG 目录安装；旧数据为空串 */
  capSource: string | null
  /** 安装入参（npm 包名或本地包名） */
  packageSpec: string | null
  /** 实际命中的仓库地址；本地包 / 目录安装为 null */
  registryUrl: string | null
  /** 客户端实测安装耗时（毫秒）；旧客户端未上报为 null，不代表 0 */
  installDurationMs: number | null
  /** 1 安装 / 0 卸载 */
  installAction: number | null
  /** 1 成功 / 0 失败 */
  installStatus: number | null
  /** 客户端上报的真实操作时间（补报场景下与入库时间不同） */
  installTime: string | null
  uninstallTime: string | null
  clientId: string | null
  clientIp: string | null
  userName: string | null
  profile: string | null
}

export interface InstallLogPage {
  list: InstallLogRow[]
  total: number
  page: number
  size: number
}

/** GET /api/v1/capability/install/logs — 安装记录流水（按操作时间倒序）。 */
export function listCapabilityInstallLogs(params: {
  /** 不传 = 插件 + 技能合并 */
  type?: 'PLUGIN' | 'SKILL'
  keyword?: string
  /** 1 安装 / 0 卸载；不传 = 两者都要 */
  action?: number
  /** 不传 = 全部环境；空串 = 只看「未指定」；具体值 = 精确筛选 */
  profile?: string
  rangeDays?: 7 | 30 | 90
  startTime?: string
  endTime?: string
  tenantId?: string
  page: number
  size: number
}): Promise<InstallLogPage> {
  return get<InstallLogPage>('/v1/capability/install/logs', { params })
}

/** 类型守卫：明细页行是否具备合法 type */
export function isCapabilityRow(row: unknown): row is CapabilityDetailRow {
  return typeof row === 'object' && row !== null && 'name' in (row as Record<string, unknown>)
}
