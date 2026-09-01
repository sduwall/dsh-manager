/**
 * 全局 API 限流规则接口（/api/v1/admin/rate-limit）。
 *
 * 管理端增删改后即时刷新集群缓存，无需重启；默认无任何规则 = 全局不限流。
 */
import { post } from './request'
import type { ApiRateLimitRule, ApiRateLimitRuleSavePayload } from '@/types/api'

/** 规则列表（含停用） */
export function listRateLimitRules(): Promise<ApiRateLimitRule[]> {
  return post<ApiRateLimitRule[]>('/v1/admin/rate-limit/list')
}

/** 新增规则 */
export function createRateLimitRule(payload: ApiRateLimitRuleSavePayload): Promise<ApiRateLimitRule> {
  return post<ApiRateLimitRule>('/v1/admin/rate-limit/create', payload)
}

/** 编辑规则 */
export function updateRateLimitRule(id: number, payload: ApiRateLimitRuleSavePayload): Promise<ApiRateLimitRule> {
  return post<ApiRateLimitRule>(`/v1/admin/rate-limit/update/${id}`, payload)
}

/** 删除规则 */
export function deleteRateLimitRule(id: number): Promise<void> {
  return post<void>(`/v1/admin/rate-limit/delete/${id}`)
}

/** 手动刷新集群缓存 */
export function refreshRateLimitCache(): Promise<void> {
  return post<void>('/v1/admin/rate-limit/refresh')
}
