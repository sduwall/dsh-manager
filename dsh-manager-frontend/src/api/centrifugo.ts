/**
 * 实时通道运维接口（对齐后端 CentrifugoController）。
 * 所有请求都走管控端 BFF，API Key 只留在后端，前端零凭据。
 */
import { get, post } from './request'

export interface CentrifugoNode {
  name: string
  version: string
  numClients: number
  numUsers: number
  numChannels: number
  uptime: number
}

export interface CentrifugoInfo {
  enabled: boolean
  nodeCount: number
  numClients: number
  numUsers: number
  numChannels: number
  nodes: CentrifugoNode[]
}

export interface CentrifugoChannel {
  name: string
  numClients: number
}

export interface CentrifugoChannels {
  enabled: boolean
  total: number
  channels: CentrifugoChannel[]
}

export interface CentrifugoClient {
  user: string
  client: string
}

export interface CentrifugoPresence {
  enabled: boolean
  channel: string
  total: number
  clients: CentrifugoClient[]
}

/** 节点概览 */
export function centrifugoInfo(): Promise<CentrifugoInfo> {
  return get<CentrifugoInfo>('/v1/centrifugo/info')
}

/** 频道列表 */
export function centrifugoChannels(): Promise<CentrifugoChannels> {
  return get<CentrifugoChannels>('/v1/centrifugo/channels')
}

/** 指定频道在线连接 */
export function centrifugoPresence(channel: string): Promise<CentrifugoPresence> {
  return get<CentrifugoPresence>('/v1/centrifugo/presence', { params: { channel } })
}

/** 手动发布消息 */
export function centrifugoPublish(channel: string, data: Record<string, unknown>): Promise<void> {
  return post<void>('/v1/centrifugo/publish', { channel, data })
}

/** 断开连接 */
export function centrifugoDisconnect(user: string, client: string): Promise<void> {
  return post<void>('/v1/centrifugo/disconnect', { user, client })
}
