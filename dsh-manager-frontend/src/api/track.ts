/**
 * 埋点配置管理接口（/api/v1/admin/track-config）。
 *
 * 后台维护事件开关、采样率、允许采集维度；SDK 低频拉取 /v1/track/config 后本地缓存。
 */
import { post } from './request'
import type { TrackConfigItem, TrackConfigSavePayload } from '@/types/api'

/** 配置列表（可按 appId 过滤） */
export function listTrackConfigs(appId?: string): Promise<TrackConfigItem[]> {
  return post<TrackConfigItem[]>('/v1/admin/track-config/list', undefined, {
    params: appId ? { appId } : undefined,
  })
}

/** 新增配置 */
export function createTrackConfig(payload: TrackConfigSavePayload): Promise<TrackConfigItem> {
  return post<TrackConfigItem>('/v1/admin/track-config/create', payload)
}

/** 编辑配置 */
export function updateTrackConfig(id: number, payload: TrackConfigSavePayload): Promise<TrackConfigItem> {
  return post<TrackConfigItem>(`/v1/admin/track-config/update/${id}`, payload)
}

/** 删除配置 */
export function deleteTrackConfig(id: number): Promise<void> {
  return post<void>(`/v1/admin/track-config/delete/${id}`)
}

/** 手动清空配置拉取缓存 */
export function refreshTrackConfigCache(): Promise<void> {
  return post<void>('/v1/admin/track-config/refresh')
}
