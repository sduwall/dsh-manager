/**
 * 角色 / 权限 / 菜单管理接口。
 *
 * 读需 role:list、permission:list；写需 role:manage、permission:manage。
 * 权限点编码是后端接口的鉴权契约，因此只支持编辑显示名/说明，不支持运行时增删。
 *
 * 菜单树是「角色 ↔ 菜单」关联的基准：角色关联父菜单即拥有其全部后代菜单，
 * 只关联子菜单则看不到同级其他菜单。
 */
import { get, post } from './request'
import type { PageResult } from '@/types/api'

export interface RoleInfo {
  roleCode: string
  roleName: string
  description: string
  builtin: boolean
  userCount: number
  permissions: string[]
  /** 直接关联的菜单编码（不含继承展开的后代菜单） */
  menus: string[]
  createTime: string
}

export interface RoleSavePayload {
  roleCode?: string
  roleName: string
  description?: string
}

export interface PermissionInfo {
  permissionCode: string
  permissionName: string
  description: string
  roles: string[]
  createTime: string
}

export interface PermissionUpdatePayload {
  permissionCode: string
  permissionName: string
  description?: string
}

export interface MenuInfo {
  menuCode: string
  menuName: string
  /** 所属分组编码；为空表示分组本身 */
  parentCode: string | null
  /** 物化路径，如 resource/models */
  menuPath: string
  /** 前端路由路径；分组本身无路由 */
  routePath: string | null
  /** 该菜单的权限点；为空表示登录即可见 */
  permissionCode: string | null
  /** 页面内还需单独功能授权的权限点（不随菜单授权自动获得） */
  extraPermissionCodes?: string[]
  /** 前端图标组件名（如 Monitor / Box）；为空时前端用默认图标 */
  icon: string
  sortOrder: number
  /** 直接关联该菜单的角色编码 */
  roleCodes: string[]
  createTime: string
}

/** 当前用户可见菜单（/menus/mine），树形结构由后端组装 */
export interface VisibleMenu extends MenuInfo {
  children: VisibleMenu[]
}

/** 每个叶子菜单自动对应的角色编码（与 IdP MenuRoleRepository.roleCodeOf 一致）。 */
export function menuRoleCode(menuCode: string): string {
  return `MENU_${menuCode.toUpperCase().replace(/-/g, '_')}`
}

/** 角色↔菜单关联的覆盖式保存请求 */
export interface RoleMenusPayload {
  menuCodes: string[]
}

/**
 * 角色视角的一条配方授权（角色 × 配方 × 权限）。
 *
 * 配方与工作台一样按条授权、按角色生效：permission 为空表示该角色在这条配方上没有权限，
 * 该行仍会返回，供编辑器在同一张表里新增授权。
 */
export interface RoleRecipeGrant {
  recipeId: number
  recipeCode: string
  titleZh: string
  /** 配方建议的 profile：与该 profile 下工作台的授权存在继承关系 */
  suggestedProfile: string
  /** MANAGE=可管理（隐含可使用） / USE=仅可使用 / null=未授权 */
  permission: 'MANAGE' | 'USE' | null
}

/** 角色↔配方授权的覆盖式保存请求（只覆盖该角色的行） */
export interface RoleRecipeGrantsPayload {
  manageRecipeIds: number[]
  useRecipeIds: number[]
}

/** 角色分页查询参数：keyword 同时匹配角色编码与名称 */
export interface RoleQueryParams {
  page?: number
  size?: number
  keyword?: string
  /** true=仅内置 / false=仅自定义，不传表示全部 */
  builtin?: boolean
}

/** 权限点分页查询参数：keyword 同时匹配权限编码与名称 */
export interface PermissionQueryParams {
  page?: number
  size?: number
  keyword?: string
}

export function listRoles(): Promise<RoleInfo[]> {
  return get<RoleInfo[]>('/v1/roles/list')
}

/** 角色分页列表（「角色管理」表格用）；分配权限等需要全量的场景仍走 listRoles。 */
export function pageRoles(params: RoleQueryParams): Promise<PageResult<RoleInfo>> {
  return post<PageResult<RoleInfo>>('/v1/roles/page', params)
}

export function createRole(payload: RoleSavePayload): Promise<RoleInfo> {
  return post<RoleInfo>('/v1/roles/create', payload)
}

export function updateRole(roleCode: string, payload: RoleSavePayload): Promise<RoleInfo> {
  return post<RoleInfo>(`/v1/roles/update/${encodeURIComponent(roleCode)}`, payload)
}

export function deleteRole(roleCode: string): Promise<void> {
  return post<void>(`/v1/roles/delete/${encodeURIComponent(roleCode)}`)
}

/** 覆盖式设置角色权限 */
export function setRolePermissions(roleCode: string, permissionCodes: string[]): Promise<RoleInfo> {
  return post<RoleInfo>(`/v1/roles/permissions/${encodeURIComponent(roleCode)}`, {
    permissionCodes,
  })
}

/** 覆盖式设置角色关联的菜单 */
export function setRoleMenus(roleCode: string, menuCodes: string[]): Promise<RoleInfo> {
  return post<RoleInfo>(`/v1/roles/menus/${encodeURIComponent(roleCode)}`, {
    menuCodes,
  })
}

/** 角色视角的配方授权：全部配方 + 该角色现有权限（读走 role:list） */
export function listRoleRecipeGrants(roleCode: string): Promise<RoleRecipeGrant[]> {
  return get<RoleRecipeGrant[]>(`/v1/roles/recipe-grants/${encodeURIComponent(roleCode)}`)
}

/** 覆盖式设置角色的配方授权：只改该角色的行，用户级授权与其它角色不受影响 */
export function setRoleRecipeGrants(
  roleCode: string,
  payload: RoleRecipeGrantsPayload,
): Promise<void> {
  return post<void>(`/v1/roles/recipe-grants/${encodeURIComponent(roleCode)}`, payload)
}

export function listPermissions(): Promise<PermissionInfo[]> {
  return get<PermissionInfo[]>('/v1/permissions/list')
}

/** 权限点分页列表（「权限管理」表格用）；角色分配权限对话框仍走 listPermissions 取全量。 */
export function pagePermissions(params: PermissionQueryParams): Promise<PageResult<PermissionInfo>> {
  return post<PageResult<PermissionInfo>>('/v1/permissions/page', params)
}

export function updatePermission(payload: PermissionUpdatePayload): Promise<PermissionInfo> {
  return post<PermissionInfo>('/v1/permissions/update', payload)
}

/** 菜单树（含每个菜单直接关联的角色编码） */
export function listMenus(): Promise<MenuInfo[]> {
  return get<MenuInfo[]>('/v1/menus/list')
}

/** 当前登录用户可见的菜单树：侧边栏动态渲染的数据源 */
export function getMyMenus(): Promise<VisibleMenu[]> {
  return get<VisibleMenu[]>('/v1/menus/mine')
}
