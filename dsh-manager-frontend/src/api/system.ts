/**
 * 运行状态 · 前端契约（只读，无副作用）。
 */
import { get } from './request'

export interface SystemCheck {
  name: string
  status: 'OK' | 'WARN' | 'DOWN' | 'SKIP'
  detail?: string
  latencyMs?: number
}

export interface SystemStatus {
  generatedAt: string
  uptimeSeconds: number
  heapUsedMb: number
  heapMaxMb: number
  threadCount: number
  dbOk: boolean
  dbLatencyMs: number
  dbPoolActive?: number
  dbPoolIdle?: number
  dbPoolMax?: number
  redisConfigured: boolean
  redisOk: boolean
  redisLatencyMs: number
  centrifugoConfigured: boolean
  centrifugoOk: boolean
  centrifugoLatencyMs: number
  diskTotalMb: number
  diskFreeMb: number
  auditQueueBacklog: number
  auditFail24h: number
  checks: SystemCheck[]
}

export function getSystemStatus(): Promise<SystemStatus> {
  return get<SystemStatus>('/v1/system/status')
}
