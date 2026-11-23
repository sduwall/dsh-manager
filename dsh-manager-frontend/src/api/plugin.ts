/**
 * 插件/技能分发中枢（管控端）· 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/plugin（受共享 Token 保护）
 * 下列接口由前端 axios + /api 代理转发到真实后端。
 */
import instance, { get, post, put } from './request'

/** 目录条目（与后端 CatalogVO 对齐）。 */
export interface CatalogItem {
  id: number
  capCode: string
  /** 工作台引用标识：PLUGIN=cordis entry id，SKILL=技能目录名；空=未关联 */
  entryId?: string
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
  /** 访问条件 JSON（AccessRule）；空=不限制。仅管理列表下发。 */
  accessRule?: string
  status?: number
  updateTime?: string
}

/** 访问条件维度。 */
export type AccessConditionType = 'MAC' | 'IP' | 'USER' | 'TENANT' | 'WORKSPACE'

export interface AccessConditionValue {
  type: AccessConditionType
  values: string[]
}

/** 访问条件规则（管理端编辑态结构化表示）。 */
export interface AccessRule {
  logic: 'AND' | 'OR'
  conditions: AccessConditionValue[]
}

/** 解析目录条目的 accessRule JSON；空/非法返回「不限制」默认规则。 */
export function parseAccessRule(json?: string): AccessRule {
  const empty: AccessRule = { logic: 'AND', conditions: [] }
  if (!json) return empty
  try {
    const parsed = JSON.parse(json) as Partial<AccessRule>
    return {
      logic: parsed.logic === 'OR' ? 'OR' : 'AND',
      conditions: Array.isArray(parsed.conditions) ? parsed.conditions : [],
    }
  } catch {
    return empty
  }
}

/** 序列化访问条件为后端存储的 JSON 字符串。 */
export function serializeAccessRule(rule: AccessRule): string {
  return JSON.stringify(rule)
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

/** 管理列表（全状态）。可按分发方式 / 能力类型 / 关键字过滤。 */
export function listPlugins(
  method?: string,
  keyword?: string,
  capType?: string
): Promise<CatalogItem[]> {
  return get<CatalogItem[]>('/v1/plugin/list', { params: { method, keyword, capType } })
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
  capType?: string
  entryId?: string
}): Promise<void> {
  return post('/v1/plugin/pull', payload)
}

/** 更新目录元数据（后端 PUT /info）。 */
export function updatePluginInfo(payload: Partial<CatalogItem>): Promise<void> {
  return put<void>('/v1/plugin/info', payload)
}

/** 删除目录条目及其包（capType 决定查插件表还是技能表）。 */
export function deletePlugin(id: number, capType = 'PLUGIN'): Promise<void> {
  return instance.delete(`/v1/plugin/${id}`, { params: { capType } }).then(() => undefined)
}

/** 读取分发设置。 */
export function getPluginSetting(): Promise<PluginSetting> {
  return get<PluginSetting>('/v1/plugin/setting')
}

/** 保存分发设置（后端 PUT /setting）。 */
export function savePluginSetting(payload: Partial<PluginSetting>): Promise<PluginSetting> {
  return put<PluginSetting>('/v1/plugin/setting', payload)
}

/** 客户端上下文（访问条件校验用；管理端不传，走豁免）。 */
export interface ClientAccessQuery {
  clientMac?: string
  clientIp?: string
  clientUser?: string
  clientTenant?: string
  clientWorkspace?: string
}

/** 下载已存储的包（带鉴权，返回 blob）。capType 决定查插件表还是技能表。 */
export function downloadPluginBlob(
  capCode: string,
  version?: string,
  capType = 'PLUGIN',
  access?: ClientAccessQuery,
): Promise<Blob> {
  return instance
    .get(`/v1/plugin/${capCode}/download`, {
      params: { version, capType, ...(access ?? {}) },
      responseType: 'blob',
    })
    .then((r) => r.data as Blob)
}

/** 历史版本列表。 */
export function listPluginVersions(capCode: string, capType = 'PLUGIN'): Promise<PluginVersion[]> {
  return get<PluginVersion[]>(`/v1/plugin/${capCode}/versions`, { params: { capType } })
}

/** 把某个已存版本设为当前上架版本（回滚）。 */
export function setActivePluginVersion(capCode: string, version: string, capType = 'PLUGIN'): Promise<void> {
  return instance
    .put(`/v1/plugin/${capCode}/active`, null, { params: { version, capType } })
    .then(() => undefined)
}
