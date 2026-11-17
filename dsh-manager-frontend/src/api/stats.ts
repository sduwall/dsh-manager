/**
 * 统计接口（对齐契约 6 节：版本分布）。
 */
import { get } from './request'
import type { VersionStatsResult } from '@/types/api'

export interface VersionStatsParams {
  startTime?: string
  endTime?: string
  tenantId?: string
  /** 已废弃：状态是会话属性、非版本维度，服务端忽略；仅为兼容旧调用保留 */
  status?: 'ONLINE' | 'CLOSED' | 'TIMEOUT' | 'SUPERSEDED'
}

/** 版本分布统计 */
export function versionStats(params: VersionStatsParams): Promise<VersionStatsResult> {
  return get<VersionStatsResult>('/v1/client/stats/version', { params })
}
