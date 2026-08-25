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
