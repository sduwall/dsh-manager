/**
 * 工作台目录（管控端）· 后端接口契约
 * ------------------------------------------------------------------
 * 路径前缀：/api/v1/workspace（管理端，仅管控端 client）
 * 客户端只读上架且当前用户有使用权限的项走 /api/v1/capability/workspace/list。
 *
 * 权限口径：管理授权隐含使用；全局 workspace:manage 可见可管全部；
 * 四组授权全空的普通用户客户端与管控端均看不到该工作台。
 *
 * 角色口径：工作台角色在工作台内维护（scene_code=WORKSPACE），只归属一个工作台。
 * 下拉只展示当前工作台角色；全局角色字段保留兼容，但管控端 UI 不再展示。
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
  /** 兼容字段：全局角色授权；管控端 UI 不展示。 */
  manageRoles: string[]
  useRoles: string[]
  /** 工作台本地角色编码（仅当前工作台有效）。 */
  manageWorkspaceRoles: string[]
  useWorkspaceRoles: string[]
  manageUsers: string[]
  useUsers: string[]
  /** 当前用户对该工作台的有效权限，由后端计算，前端不能自行推断。 */
  canManage: boolean
  canUse: boolean
  /** 启用的 cordis 插件 id 白名单；空数组表示不裁剪（全量启用父 profile 插件）。 */
  pluginIds: string[]
  /** 该工作台可见的技能目录名；空数组表示沿用默认技能根。 */
  skills: string[]
  /**
   * 适用 dsh 版本区间（如 `>=0.2.2-rc.5 <0.3.0`）；`*`/空 = 不限制。
   * 保存前与所选插件/技能各自要求的区间做交集，冲突当场提示。
   */
  dshVersionRange?: string
  sortOrder: number
  status: number
  updateTime?: string
}

export type WorkspacePayload = Omit<WorkspaceItem, 'id' | 'updateTime' | 'canManage' | 'canUse'>

/** 管理列表：当前用户可见的全部状态工作台。 */
export function listWorkspaces(): Promise<WorkspaceItem[]> {
  return get<WorkspaceItem[]>('/v1/workspace/list')
}

/** 工作台本地角色：只归属一个工作台，编码创建后不变。 */
export interface WorkspaceRoleItem {
  id: number
  workspaceId: number
  sceneCode: string
  roleCode: string
  roleName: string
  description: string
  memberSubs: string[]
  createTime?: string
  updateTime?: string
}

export type WorkspaceRolePayload = Pick<WorkspaceRoleItem, 'roleCode' | 'roleName' | 'description' | 'memberSubs'>

/** 授权编辑器候选：不传 workspaceId 时只返回用户（新增工作台尚无本地角色）。 */
export interface WorkspaceOptions {
  roles: WorkspaceRoleItem[]
  users: Array<{ sub: string; username: string; displayName: string }>
}
export function getWorkspaceOptions(workspaceId?: number): Promise<WorkspaceOptions> {
  return get<WorkspaceOptions>('/v1/workspace/options', {
    params: workspaceId == null ? undefined : { workspaceId },
  })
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

/** 工作台本地角色 CRUD。 */
export function listWorkspaceRoles(workspaceId: number): Promise<WorkspaceRoleItem[]> {
  return get<WorkspaceRoleItem[]>(`/v1/workspace/${workspaceId}/roles`)
}
export function createWorkspaceRole(workspaceId: number, payload: WorkspaceRolePayload): Promise<WorkspaceRoleItem> {
  return post<WorkspaceRoleItem>(`/v1/workspace/${workspaceId}/roles`, payload)
}
export function updateWorkspaceRole(roleId: number, payload: WorkspaceRolePayload): Promise<WorkspaceRoleItem> {
  return put<WorkspaceRoleItem>(`/v1/workspace/roles/${roleId}`, payload)
}
export function deleteWorkspaceRole(roleId: number): Promise<void> {
  return instance.delete(`/v1/workspace/roles/${roleId}`).then(() => undefined)
}
