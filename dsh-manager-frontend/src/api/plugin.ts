/**
 * 插件分发中枢（管控端）· 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/plugin（受共享 Token 保护）
 * 下列接口由前端 axios + /api 代理转发到真实后端。
 */
import instance, { get, post } from './request'

/** 目录条目（与后端 CatalogVO 对齐）。 */
export interface CatalogItem {
  id: number
  capCode: string
  name?: string
  description?: string
  capType?: string
  version?: string
  author?: string
  downloadUrl?: string
  installSpec?: string
  installMethod?: string
  tags?: string
  cover?: string
  status?: number
  updateTime?: string
}

/** 分发设置。 */
export interface PluginSetting {
  sourceBaseUrl: string
  storagePath: string
}

/** 管理列表（全状态）。 */
export function listPlugins(method?: string, keyword?: string): Promise<CatalogItem[]> {
  return get<CatalogItem[]>('/v1/plugin/list', { params: { method, keyword } })
}

/** 上传包（multipart）。 */
export function uploadPlugin(form: FormData): Promise<void> {
  return instance.post('/v1/plugin/upload', form).then(() => undefined)
}

/** 一键从源 registry 拉取缓存。 */
export function pullPlugin(payload: {
  capCode: string
  version: string
  pkg?: string
  sourceUrl?: string
}): Promise<void> {
  return post('/v1/plugin/pull', payload)
}

/** 更新目录元数据。 */
export function updatePluginInfo(payload: Partial<CatalogItem>): Promise<void> {
  return post('/v1/plugin/info', payload)
}

/** 删除目录条目及其包。 */
export function deletePlugin(id: number): Promise<void> {
  return instance.delete(`/v1/plugin/${id}`).then(() => undefined)
}

/** 读取分发设置。 */
export function getPluginSetting(): Promise<PluginSetting> {
  return get<PluginSetting>('/v1/plugin/setting')
}

/** 保存分发设置。 */
export function savePluginSetting(payload: Partial<PluginSetting>): Promise<PluginSetting> {
  return post<PluginSetting>('/v1/plugin/setting', payload)
}

/** 下载已存储的包（带鉴权，返回 blob）。 */
export function downloadPluginBlob(capCode: string, version?: string): Promise<Blob> {
  return instance
    .get(`/v1/plugin/${capCode}/download`, { params: { version }, responseType: 'blob' })
    .then((r) => r.data as Blob)
}
