/**
 * 会话查询接口（对齐契约 2~5 节：在线列表/概览、详情、时序、异常列表）。
 */
import { get } from './request'
import type {
  OnlineSession,
  OnlineSummary,
  PageResult,
  TimelineResult,
  ExceptionSession,
} from '@/types/api'

export interface OnlineQueryParams {
  page?: number
  size?: number
  clientId?: string
  apiKey?: string
  userId?: string
  userName?: string
  department?: string
  tenantId?: string
  clientVersion?: string
  userIp?: string
  /** 状态筛选：ONLINE/CLOSED/TIMEOUT/SUPERSEDED；不传查全部 */
  status?: string
}

export interface ExceptionQueryParams {
  page?: number
  size?: number
  startTime?: string
  endTime?: string
  tenantId?: string
  clientVersion?: string
}

/** 实时在线列表 */
export function listOnline(params: OnlineQueryParams): Promise<PageResult<OnlineSession>> {
  return get<PageResult<OnlineSession>>('/v1/client/session/query/online', { params })
}

/** 在线统计概览 */
export function onlineSummary(): Promise<OnlineSummary> {
  return get<OnlineSummary>('/v1/client/session/query/online/summary')
}

/** 会话主表详情 */
export function sessionDetail(clientId: string, loginTime: string): Promise<OnlineSession> {
  const lt = encodeURIComponent(loginTime)
  return get<OnlineSession>(`/v1/client/session/query/${clientId}/${lt}`)
}

/** 会话上报时序 */
export function sessionTimeline(
  clientId: string,
  loginTime: string,
  page?: number,
  size?: number,
): Promise<TimelineResult> {
  const lt = encodeURIComponent(loginTime)
  return get<TimelineResult>(`/v1/client/session/query/${clientId}/${lt}/timeline`, {
    params: { page, size },
  })
}

/** 异常会话列表 */
export function listExceptions(params: ExceptionQueryParams): Promise<PageResult<ExceptionSession>> {
  return get<PageResult<ExceptionSession>>('/v1/client/session/query/exceptions', { params })
}
