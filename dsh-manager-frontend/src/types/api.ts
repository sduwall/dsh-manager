/**
 * 与后端接口契约对齐的类型定义（依据 requirements/20260820_api.md 第 9 节，位于本模块 requirements 目录）。
 * 手工对齐，避免引入代码生成复杂度。
 */

export interface ApiResult<T> {
  code: number
  message: string
  data: T | null
}

export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  size: number
}

export type SessionStatus = 'ONLINE' | 'CLOSED' | 'TIMEOUT'
export type ReportType = 'LOGIN' | 'HEARTBEAT' | 'CLOSE' | 'TIMEOUT'

export interface OnlineSession {
  clientId: string
  /** 客户端上报携带的 API Key（仅作上报信息展示/审计，不参与鉴权） */
  apiKey?: string
  userId?: string
  userName?: string
  department?: string
  tenantId?: string
  userIp?: string
  clientVersion?: string
  loginTime: string
  closeTime?: string
  onlineDuration: number
  exceptionInfo?: string
  status: SessionStatus
  lastHeartbeatTime?: string
  reportTime?: string
}

export interface KeyCount {
  key: string
  count: number
}

export interface OnlineSummary {
  onlineTotal: number
  byTenant: KeyCount[]
  byDepartment: KeyCount[]
  byVersion: KeyCount[]
}

export interface TimelineItem {
  reportType: ReportType
  reportTime: string
  serverTime: string
  /** 该次上报携带的 API Key（仅作上报信息展示/审计，不参与鉴权） */
  apiKey?: string
  onlineDuration?: number
  userIp?: string
  clientVersion?: string
  exceptionInfo?: string
}

export interface TimelineResult extends PageResult<TimelineItem> {
  truncated: boolean
}

export interface VersionStat {
  clientVersion: string
  onlineCount: number
  totalCount: number
  ratio: number
}

export interface VersionStatsResult {
  list: VersionStat[]
}

export interface ExceptionSession extends OnlineSession {}

/**
 * 能力生态分析 · 核心指标卡
 *  - count / installCount / invokeCount 与 useRatio 联合作为 4 块指标卡数据源
 *  - weekRatio / monthRatio / quarterRatio：与上一周期（上一周 / 上一月 / 上一季度）的环比百分比
 *    正值表示上升，负值表示下降；保留两位小数（如 6.5 / -6.7）。前端展示时附加"上升/下降"提示文案。
 *  - type 字段决定显示"插件"还是"技能"语义。
 */
export interface CapabilityOverview {
  /** 统计类型：PLUGIN 插件 / SKILL 技能 */
  type: 'PLUGIN' | 'SKILL'
  /** 数量：当前上线的插件/技能总数 */
  count: number
  /** 安装次数：统计周期内的累计安装次数 */
  installCount: number
  /** 调用次数：统计周期内的累计调用次数 */
  invokeCount: number
  /** 安装成功率：安装成功次数 / 安装尝试次数 × 100%（百分比 0~100） */
  useRatio: number
  /** 数量 · 周环比 */
  weekRatio: number
  /** 安装次数 · 周环比 */
  installWeekRatio: number
  /** 调用次数 · 周环比 */
  invokeWeekRatio: number
  /** 安装成功率 · 周环比（可能为负值，表示成功率下滑） */
  useRatioWeekRatio: number
}

/**
 * 使用热度 TOP10 数据点
 *  - 同一指标支持"调用次数 / 使用用户数"切换，前端通过 metric 参数请求对应排序的明细
 */
export interface TopItem {
  /** 排名（1-based） */
  rank: number
  /** 插件/技能名称 */
  name: string
  /** 所属类型（与 type 对应） */
  type: 'PLUGIN' | 'SKILL'
  /** 调用次数 */
  invokeCount: number
  /** 使用用户数 */
  userCount: number
}

/**
 * 折线 / 柱状趋势通用数据点
 *  - 适用于「安装趋势」（柱 + 折线叠加）和「使用趋势」（双 Y 轴折线）
 *  - 日期以 yyyy-MM-dd 形式给出，前端根据统计周期动态显示标签
 */
export interface TrendItem {
  /** 日期（yyyy-MM-dd） */
  date: string
  /** 安装数量（用于安装趋势柱状图） */
  installCount?: number
  /** 安装数量增长率（百分比，用于安装趋势折线图，正负均可） */
  installGrowth?: number
  /** 调用次数（用于使用趋势主轴） */
  invokeCount?: number
  /** 使用用户数（用于使用趋势次轴） */
  userCount?: number
}

/**
 * 本地安装分布区间桶
 *  - 安装分布（按用户安装数量区间统计）：如 0-5 个、6-10 个 … 26+ 个
 *  - 安装趋势（按日期）也可复用该结构，前端根据 metric 参数走对应分支
 */
export interface DistributionBucket {
  /** 区间标签（如 "0-5 个"、"06-01"，根据 metric 不同而不同） */
  label: string
  /** 用户数 */
  userCount: number
  /** 安装数（仅安装分布使用） */
  installCount?: number
}

/**
 * 明细页行 · 与表格列对齐
 */
export interface CapabilityDetailRow {
  /** 插件/技能名称 */
  name: string
  /** 所属类型 */
  type: 'PLUGIN' | 'SKILL'
  /** 调用量 */
  invokeCount: number
  /** 使用用户数 */
  userCount: number
  /** 安装成功率（百分比 0~100） */
  useRatio: number
}

/**
 * 单个插件/技能明细（含每日趋势），通过 by-name 接口获取
 */
export interface CapabilityDetailInfo extends CapabilityDetailRow {
  /** 每日调用/用户趋势（前端 master-detail 右侧详情图使用） */
  daily: TrendItem[]
  /** 首次发布或最近一次更新时间（ISO，可选） */
  recentActiveTime?: string
  /** 简述，可选 */
  description?: string
}

export interface CapabilityDetailResult extends PageResult<CapabilityDetailRow> {}

/**
 * 模型生效时间区间入参（每天的小时区间，左闭右开）。
 *
 * 如 `{startHour: 1, endHour: 4}` 表示每天 1:00~3:59 生效，4 点起不生效。
 * startHour 取 0~23，endHour 取 1~24（24 表示生效至当天 23:59），须 startHour < endHour。
 */
export interface EffectivePeriod {
  startHour: number
  endHour: number
}

/** 模型生效时间区间出参（字段名同入参，取值为带分钟的字符串，如 `1:00`） */
export interface EffectivePeriodView {
  startHour: string
  endHour: string
}

export interface ModelInfo {
  id: number
  displayModelId: string
  realModelId: string
  /** 模型类型，如 文本、多模态 */
  modelType?: string
  /** 空数组/未返回表示全天生效 */
  effectivePeriods?: EffectivePeriodView[]
  remark?: string
  createBy?: string
  updateBy?: string
  createTime?: string
  updateTime?: string
}
