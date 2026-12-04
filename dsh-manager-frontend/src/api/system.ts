/**
 * 运行状态 · 前端契约（只读，无副作用）。
 *
 * 多实例部署下的三个口径：
 * - listInstances()：全部实例的聚合视图，页面首屏用；
 * - getInstanceStatus(id)：某台实例的体检明细（离线实例给最后一帧快照）；
 * - getSystemStatus()：当前处理请求的那台实例的实时快照，排障时用。
 */
import request, { get, post, put } from './request'

export interface SystemCheck {
  name: string
  status: 'OK' | 'WARN' | 'DOWN' | 'SKIP'
  detail?: string
  latencyMs?: number
  /** INSTANCE = 该实例自身；DEPENDENCY = 它连的外部依赖（已在「依赖服务」里单独展示）。旧快照可能为空。 */
  category?: 'INSTANCE' | 'DEPENDENCY'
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
  /** 服务名（spring.application.name），页面按它分组 */
  serviceName?: string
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
  /** 依赖服务（MySQL/Redis 节点、Centrifugo、OIDC），按 kind+地址跨实例合并。 */
  dependencies?: DependencyRow[]
}

/** 一行依赖服务：多台实例各测一次，这里合并成一行并按最差状态展示。 */
export interface DependencyRow {
  /** MYSQL / REDIS / CENTRIFUGO / OIDC */
  kind: string
  name: string
  address?: string
  status: string
  detail?: string
  latencyMs?: number
  /** 上报该项的实例数 */
  instances: number
  okInstances: number
  warnInstances: number
  downInstances: number
  /** 逐实例探测明细，点开某节点时展示 */
  probes?: DependencyProbe[]
}

export interface DependencyProbe {
  instanceId: string
  serviceName?: string
  status: string
  detail?: string
  latencyMs?: number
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

/**
 * 依赖节点清单：体检要逐节点探测的 MySQL / Redis。
 *
 * 清单存在后端库里（tbl_monitor_node），不写配置文件——改完 10s 内所有实例自动生效，
 * 多实例部署下也不用逐台重启。
 */
export interface MonitorNode {
  id: number
  /** MYSQL / REDIS */
  nodeType: string
  host: string
  port: number
  label?: string
  /** 1 启用 / 0 停用 */
  enabled: number
  sortOrder?: number
  createTime?: string
  updateTime?: string
  /** host:port，后端算好，前端直接显示 */
  address?: string
}

export interface MonitorNodePayload {
  nodeType: string
  host: string
  port: number
  label?: string
  enabled?: number
  sortOrder?: number
}

export function listMonitorNodes(): Promise<MonitorNode[]> {
  return get<MonitorNode[]>('/v1/system/monitor-nodes')
}

export function createMonitorNode(payload: MonitorNodePayload): Promise<MonitorNode> {
  return post<MonitorNode>('/v1/system/monitor-nodes', payload)
}

export function updateMonitorNode(id: number, payload: MonitorNodePayload): Promise<MonitorNode> {
  return put<MonitorNode>(`/v1/system/monitor-nodes/${id}`, payload)
}

export function deleteMonitorNode(id: number): Promise<void> {
  return request.delete(`/v1/system/monitor-nodes/${id}`).then((r) => r.data?.data as void)
}

