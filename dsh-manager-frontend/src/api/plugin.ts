/**
 * 插件分发中枢（管控端）· 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/plugin（受共享 Token 保护）
 * 下列接口由前端 axios + /api 代理转发到真实后端。
 */
import instance, { get, post, put } from './request'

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

/**
 * 已落盘的一个插件包版本（模型 A：目录只上架一个版本，本地可存多个）。
 * active=true 表示它是市场目录当前指向的版本。
 */
export interface PluginVersion {
  id: number
  capCode: string
  version: string
  fileName: string
  sizeBytes: number
  checksum: string
  sourceType: string
  active: boolean
  createTime: string
  updateTime: string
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

/** 更新目录元数据（后端 PUT /info）。 */
export function updatePluginInfo(payload: Partial<CatalogItem>): Promise<void> {
  return put<void>('/v1/plugin/info', payload)
}

/** 删除目录条目及其包。 */
export function deletePlugin(id: number): Promise<void> {
  return instance.delete(`/v1/plugin/${id}`).then(() => undefined)
}

/** 读取分发设置。 */
export function getPluginSetting(): Promise<PluginSetting> {
  return get<PluginSetting>('/v1/plugin/setting')
}

/** 保存分发设置（后端 PUT /setting）。 */
export function savePluginSetting(payload: Partial<PluginSetting>): Promise<PluginSetting> {
  return put<PluginSetting>('/v1/plugin/setting', payload)
}

/** 下载已存储的包（带鉴权，返回 blob）。 */
export function downloadPluginBlob(capCode: string, version?: string): Promise<Blob> {
  return instance
    .get(`/v1/plugin/${capCode}/download`, { params: { version }, responseType: 'blob' })
    .then((r) => r.data as Blob)
}

/** 历史版本列表。 */
export function listPluginVersions(capCode: string): Promise<PluginVersion[]> {
  return get<PluginVersion[]>(`/v1/plugin/${capCode}/versions`)
}

/** 把某个已存版本设为当前上架版本（回滚）。 */
export function setActivePluginVersion(capCode: string, version: string): Promise<void> {
  return instance
    .put(`/v1/plugin/${capCode}/active`, null, { params: { version } })
    .then(() => undefined)
}
