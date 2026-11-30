/**
 * 工作台目录（管控端）· 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/workspace（管理端，仅管控端 client）
 * 客户端只读上架且当前用户有使用权限的项走 /api/v1/capability/workspace/list。
 *
 * 权限口径：管理授权隐含使用；全局 workspace:manage 可见可管全部；
 * 四组授权全空的普通用户客户端与管控端均看不到该工作台。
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
  /** 64x64 PNG base64；展示时拼 data:image/png;base64, 前缀。 */
  iconBase64: string
  /** 授权：角色编码 / 用户 sub；管理授权隐含使用。 */
  manageRoles: string[]
  useRoles: string[]
  manageUsers: string[]
  useUsers: string[]
  /** 当前用户对该工作台的有效权限，由后端计算，前端不能自行推断。 */
  canManage: boolean
  canUse: boolean
  /** 启用的 cordis 插件 id 白名单；空数组表示不裁剪（全量启用父 profile 插件）。 */
  pluginIds: string[]
  /** 该工作台可见的技能目录名；空数组表示沿用默认技能根。 */
  skills: string[]
  sortOrder: number
  status: number
  updateTime?: string
}

export type WorkspacePayload = Omit<WorkspaceItem, 'id' | 'updateTime' | 'canManage' | 'canUse'>

/** 管理列表：当前用户可见的全部状态工作台。 */
export function listWorkspaces(): Promise<WorkspaceItem[]> {
  return get<WorkspaceItem[]>('/v1/workspace/list')
}

/** 授权编辑器候选。 */
export interface WorkspaceOptions {
  roles: string[]
  users: Array<{ sub: string; username: string; displayName: string }>
}
export function getWorkspaceOptions(): Promise<WorkspaceOptions> {
  return get<WorkspaceOptions>('/v1/workspace/options')
}

/** 上传图标：后端归一化为 64x64 PNG，返回 base64（不含前缀）。 */
export function uploadWorkspaceIcon(file: File): Promise<string> {
  const form = new FormData()
  form.append('file', file)
  return post<string>('/v1/workspace/icon', form)
}

/** 新增。 */
export function createWorkspace(payload: WorkspacePayload): Promise<WorkspaceItem> {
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
