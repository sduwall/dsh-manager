/**
 * 审计日志 · 前端契约
 * ------------------------------------------------------------------
 * 后端由 AuditFilter 统一记录所有非 GET 的 /api 变更请求（插件/技能/配方/工作台/
 * 模型/发版/用户/角色/菜单/通用配置等），本页只做只读检索；没有删除接口。
 */
import { get } from './request'

export interface AuditLogItem {
  id: number
  module: string
  moduleLabel: string
  action: string
  actionLabel: string
  targetType?: string
  targetId?: string
  targetHint?: string
  operatorSub?: string
  operatorName?: string
  actorType?: string
  clientIp?: string
  userAgent?: string
  requestMethod?: string
  requestUri?: string
  requestBody?: string
  queryString?: string
  result?: 'SUCCESS' | 'FAIL'
  httpStatus?: number
  errorMessage?: string
  durationMs?: number
  createTime?: string
}

export function listAuditLogs(params: {
  module?: string
  action?: string
  result?: string
  operator?: string
  keyword?: string
  from?: string
  to?: string
  limit?: number
}): Promise<AuditLogItem[]> {
  return get<AuditLogItem[]>('/v1/audit/list', { params })
}

export function getAuditLog(id: number): Promise<AuditLogItem> {
  return get<AuditLogItem>(`/v1/audit/${id}`)
}
