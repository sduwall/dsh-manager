/**
 * 与后端接口契约对齐的类型定义（依据 requirements/20260820_api.md 第 9 节）。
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
