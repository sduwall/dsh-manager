/**
 * 审计日志 · 前端契约
 * ------------------------------------------------------------------
 * 后端由 AuditFilter 统一记录所有非 GET 的 /api 变更请求（插件/技能/配方/工作台/
 * 模型/发版/用户/角色/菜单/通用配置等），本页只做只读检索；没有删除接口。
 */
import instance, { get } from './request'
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
  /**
   * 勾选导出：逗号分隔的审计 id。有值时后端只按这些 id 取数、忽略上面的筛选条件；
   * 留空则按筛选条件导出全部（受导出上限约束）。
   *
   * 用逗号串而不是数组：axios 默认把数组序列化成 `ids[]=1&ids[]=2`，Spring 的
   * `List<Long> ids` 绑不上，会静默变成「没勾选 → 导出全部」。
   */
  ids?: string
}): Promise<Blob> {
  // 二进制响应不能用 `get<T>()`：拦截器对 blob 原样放行，返回值就是 AxiosResponse，
  // 再取 `.data.data` 会拿到 undefined（`URL.createObjectURL(undefined)` 直接抛错，
  // 页面只看到「导出失败」而网络面板里其实是 200）。这里直接取 `.data`。
  return instance
    .get('/v1/audit/export', { params, responseType: 'blob' })
    .then((response) => response.data as Blob)
}

/** 我的操作记录（任何登录用户可用，按本人 sub 过滤）。 */
export function listMyAuditLogs(limit = 50): Promise<AuditLogItem[]> {
  return get<AuditLogItem[]>('/v1/audit/mine', { params: { limit } })
}

/**
 * 把勾选的审计 id 拼成 `export` 接口要的逗号串。
 *
 * 空选择返回 undefined（= 不传 ids，后端按筛选导全部）；去重并丢弃非法 id，
 * 避免页面上重复勾选/占位行把请求撑脏。
 */
export function auditIdsParam(ids: number[]): string | undefined {
  const clean = Array.from(new Set(ids.filter((id) => Number.isInteger(id) && id > 0)))
  return clean.length > 0 ? clean.join(',') : undefined
}
