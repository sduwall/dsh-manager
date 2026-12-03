/**
 * 审计日志 · 前端契约
 * ------------------------------------------------------------------
 * 后端由 AuditFilter 统一记录所有非 GET 的 /api 变更请求（插件/技能/配方/工作台/
 * 模型/发版/用户/角色/菜单/通用配置等），本页只做只读检索；没有删除接口。
 */
import { get } from './request'
import type { PageResult } from '@/types/api'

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

/** 分页查询：审计表只增不减，页面必须能翻到底而不是只看最近 200 条。 */
export function pageAuditLogs(params: {
  module?: string
  action?: string
  result?: string
  operator?: string
  keyword?: string
  from?: string
  to?: string
  page?: number
  size?: number
}): Promise<PageResult<AuditLogItem>> {
  return get<PageResult<AuditLogItem>>('/v1/audit/page', { params })
}

/** 导出 CSV（带 BOM）：返回二进制由页面触发下载，token 走正常请求头。 */
export function exportAuditLogs(params: {
  module?: string
  action?: string
  result?: string
  operator?: string
  keyword?: string
  from?: string
  to?: string
}): Promise<Blob> {
  return get<Blob>('/v1/audit/export', { params, responseType: 'blob' })
}

/** 我的操作记录（任何登录用户可用，按本人 sub 过滤）。 */
export function listMyAuditLogs(limit = 50): Promise<AuditLogItem[]> {
  return get<AuditLogItem[]>('/v1/audit/mine', { params: { limit } })
}
