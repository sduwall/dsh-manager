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
  /**
   * 该条目要求的 dsh 运行时版本区间（如 `>=0.2.2-rc.5 <0.3.0`）；`*`/空=不限制。
   * 配置工作台 / 配方时与目标区间求交集，冲突当场提示，不必等安装失败。
   */
  dshVersionRange?: string
  status?: number
  updateTime?: string
}

/**
 * 访问条件维度。
 *
 * MAC / IP / USER / TENANT / WORKSPACE 由客户端自报（软管控）；
 * GROUP / ROLE 由管控端按登录身份判定（token 角色 + 分组表），客户端无法伪造，
 * 用于「指定用户组、角色或用户可用」。未配置任何条件即不限制。
 */
export type AccessConditionType = 'MAC' | 'IP' | 'USER' | 'TENANT' | 'WORKSPACE' | 'GROUP' | 'ROLE'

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

/**
 * 按本地已落盘的包解析它要求的 dsh 版本区间（读包内 package.json 的
 * @deepseek-ai/dsh-shell-env / dsh-system-prompt 声明，与 dsh 安装校验同源）。
 * 解析成功时后端也会回写目录，前提是目录里还没填过（`*`）。
 */
export function deriveDshRange(params: {
  capCode: string
  version: string
  capType?: string
}): Promise<{ dshVersionRange: string }> {
  return get<{ dshVersionRange: string }>('/v1/plugin/dsh-range', { params })
}

/** 引用方工作台（一条工作台 ↔ 插件/技能 的引用关系）。 */
export interface CatalogWorkspaceRef {
  id: number
  workspaceCode: string
  /** 工作台归属的 dsh profile 名 */
  profileCode: string
  titleZh: string
  /** 1=上架 0=下架（下架不被客户端套用，但仍算引用） */
  status: number
  /** 命中的能力类型：PLUGIN / SKILL（对应 tbl_profile_asset.cap_type） */
  refField: string
}

/** 引用方 profile 配方（tbl_profile_asset 里的一条包规格）。 */
export interface CatalogRecipeRef {
  id: number
  recipeCode: string
  titleZh: string
  /** 配方建议的 profile 名：客户端按它建 profile，强制删除时一起下线 */
  suggestedProfile: string
  status: number
  /** 命中的包规格原文 */
  bundleSpec: string
}

/** 插件/技能的引用明细。 */
export interface CatalogRefs {
  id: number
  capCode: string
  capType: string
  /** 工作台引用 id；为空说明该条目还没配置引用标识，任何工作台都不会引用它 */
  entryId?: string
  name?: string
  total: number
  workspaces: CatalogWorkspaceRef[]
  /** 去重后的 profile，强制删除时按它定位要下线的客户端 */
  profileCodes: string[]
  /** 空白名单（[]=不裁剪）的工作台数量：没有显式引用，但默认能用全部插件/技能 */
  implicitTotal: number
  implicitWorkspaceCodes: string[]
  implicitProfileCodes: string[]
  /** 引用该条目的配方数量与明细 */
  recipeTotal: number
  recipes: CatalogRecipeRef[]
}

/** 删除结果（强制删除时带清理与下线统计）。 */
export interface CatalogDeleteResult {
  id: number
  capCode: string
  capType: string
  forced: boolean
  removedWorkspaceCount: number
  removedRecipeCount: number
  workspaceCodes: string[]
  recipeCodes: string[]
  profileCodes: string[]
  /** 已断开的在线客户端数；实时通道未配置时为 0 */
  notifiedClientCount: number
  notice?: string
}

/** 查询引用明细（capType 决定查插件表还是技能表）。 */
export function getPluginReferences(id: number, capType = 'PLUGIN'): Promise<CatalogRefs> {
  return get<CatalogRefs>(`/v1/plugin/${id}/references`, { params: { capType } })
}

/**
 * 删除目录条目及其包（capType 决定查插件表还是技能表）。
 *
 * <p>force=false 时若仍被工作台引用会失败并给出引用方；force=true 会摘除工作台里的引用，
 * 并通知/断开正在使用这些工作台或 profile 的客户端。
 */
export function deletePlugin(
  id: number,
  capType = 'PLUGIN',
  options?: { force?: boolean; reason?: string },
): Promise<CatalogDeleteResult | undefined> {
  return instance
    .delete(`/v1/plugin/${id}`, {
      params: { capType, force: options?.force || undefined, reason: options?.reason || undefined },
    })
    .then((r) => r.data?.data as CatalogDeleteResult | undefined)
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

