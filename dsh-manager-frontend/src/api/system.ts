/**
 * 运行状态 · 前端契约（只读，无副作用）。
 *
 * 多实例部署下的三个口径：
 * - listInstances()：全部实例的聚合视图，页面首屏用；
 * - getInstanceStatus(id)：某台实例的体检明细（离线实例给最后一帧快照）；
 * - getSystemStatus()：当前处理请求的那台实例的实时快照，排障时用。
 */
import { get } from './request'

export interface SystemCheck {
  name: string
  status: 'OK' | 'WARN' | 'DOWN' | 'SKIP'
  detail?: string
  latencyMs?: number
}

export interface SystemStatus {
  instanceId?: string
  hostname?: string
  port?: number
  version?: string
  startTime?: string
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

/** 单个实例摘要（聚合列表的一行）。 */
export interface InstanceStatusRow {
  instanceId: string
  hostname?: string
  ip?: string
  port?: number
  version?: string
  startTime?: string
  heartbeatTime?: string
  online: boolean
  heartbeatAgeSeconds: number
  /** OK / WARN / DOWN / OFFLINE / UNKNOWN */
  status: string
  worstCheckName?: string
  worstCheckDetail?: string
  heapUsedMb: number
  heapMaxMb: number
  uptimeSeconds: number
  diskFreeMb: number
  diskTotalMb: number
  dbLatencyMs: number
}

export interface InstanceOverview {
  generatedAt: string
  total: number
  online: number
  offline: number
  worstStatus: string
  versions: Record<string, number>
  instances: InstanceStatusRow[]
}

export function getSystemStatus(): Promise<SystemStatus> {
  return get<SystemStatus>('/v1/system/status')
}

export function listInstances(): Promise<InstanceOverview> {
  return get<InstanceOverview>('/v1/system/instances')
}

export function getInstanceStatus(instanceId: string): Promise<SystemStatus> {
  return get<SystemStatus>(`/v1/system/instances/${encodeURIComponent(instanceId)}`)
}
