/**
 * 本地插件/技能（客户端本地安装）· 管控端接口契约
 * ----------------------------------------------------------
 * 路径前缀：/api/v1/local-capability，全部要求 plugin:manage。
 * axios 的 baseURL 是 /api，所以这里统一写 /v1/...。
 */
import instance, { get, put } from './request'

export type LocalCapType = 'PLUGIN' | 'SKILL'
export type ShareSubjectType = 'CLIENT' | 'USER' | 'GROUP' | 'ROLE'
export type ShareTargetType = 'PROFILE' | 'WORKSPACE'

/** 单个共享目标：给谁（subject） + 在哪（target），两者同时命中才生效。 */
export interface LocalCapabilityShare {
  subjectType: ShareSubjectType
  subjectValue: string
  targetType: ShareTargetType
  targetCode: string
}

export interface LocalCapabilityItem {
  capUid: string
  capType: LocalCapType
  capName: string
  capVersion: string
  description: string
  ownerName: string
  ownerClientId: string
  sizeBytes: number
  checksum: string
  shareScope: 'PRIVATE' | 'SHARED'
  createTime: string
  shares: LocalCapabilityShare[]
  /** 客户端视角：OWNER / CLIENT / USER / GROUP / ROLE */
  matchedBy?: string
  downloadPath?: string
}

/** 列表（可按类型/关键字过滤）。 */
export function listLocalCapabilities(capType?: string, keyword?: string): Promise<LocalCapabilityItem[]> {
  return get<LocalCapabilityItem[]>('/v1/local-capability/list', {
    params: { capType: capType || undefined, keyword: keyword || undefined },
  })
}

/** 整体替换共享目标；传空数组 = 收回全部共享（回到私有）。 */
export function saveLocalCapabilityShares(
  capUid: string,
  shares: LocalCapabilityShare[],
): Promise<LocalCapabilityItem> {
  return put<LocalCapabilityItem>(`/v1/local-capability/${capUid}/share`, { shares })
}

/** 删除记录与管控端存储的安装包。 */
export async function deleteLocalCapability(capUid: string): Promise<void> {
  await instance.delete(`/v1/local-capability/${capUid}`)
}
