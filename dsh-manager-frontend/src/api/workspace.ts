/**
 * 工作台目录（管控端）· 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/workspace（管理端，需 workspace:manage 权限且仅管控端 client）
 * 客户端只读上架项走 /api/v1/capability/workspace/list（见桌面端 workspaceApi.ts）。
 *
 * 工作台与配方并存且职责不同：
 *   配方（recipe）  → 装哪些包（bundles）
 *   工作台（workspace）→ 以什么身份运行（归属 profile + 启用插件白名单 + 技能集）
 */
import instance, { get, post, put } from './request'

/** 工作台条目（与后端 WorkspaceVO 对齐）。 */
export interface WorkspaceItem {
  id: number
  workspaceCode: string
  /** 归属的 dsh profile 名；工作台共享其 node_modules。 */
  profileCode: string
  titleZh: string
  titleEn: string
  descZh: string
  descEn: string
  /** 启用的 cordis 插件 id 白名单；空数组表示不裁剪（全量启用父 profile 插件）。 */
  pluginIds: string[]
  /** 该工作台可见的技能目录名；空数组表示沿用默认技能根。 */
  skills: string[]
  sortOrder: number
  status: number
  updateTime?: string
}

/** 管理列表（全状态）。 */
export function listWorkspaces(): Promise<WorkspaceItem[]> {
  return get<WorkspaceItem[]>('/v1/workspace/list')
}

/** 新增。 */
export function createWorkspace(
  payload: Omit<WorkspaceItem, 'id' | 'updateTime'>
): Promise<WorkspaceItem> {
  return post<WorkspaceItem>('/v1/workspace', payload)
}

/** 编辑。 */
export function updateWorkspace(payload: WorkspaceItem): Promise<WorkspaceItem> {
  return put<WorkspaceItem>('/v1/workspace', payload)
}

/** 删除。 */
export function deleteWorkspace(id: number): Promise<void> {
  return instance.delete(`/v1/workspace/${id}`).then(() => undefined)
}
