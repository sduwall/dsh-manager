/**
 * 统计接口（对齐契约 6 节：版本分布）。
 */
import { get } from './request'
import type { VersionStat } from '@/types/api'

export interface VersionStatsParams {
  startTime?: string
  endTime?: string
  tenantId?: string
  status?: 'ONLINE' | 'CLOSED' | 'TIMEOUT' | 'SUPERSEDED'
}

export interface VersionStatsResult {
  list: VersionStat[]
}

/** 版本分布统计 */
export function versionStats(params: VersionStatsParams): Promise<VersionStatsResult> {
  return get<VersionStatsResult>('/v1/client/stats/version', { params })
}
