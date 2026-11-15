/**
 * 角色 / 权限管理接口。
 *
 * 读需 role:list、permission:list；写需 role:manage、permission:manage。
 * 权限点编码是代码常量契约，因此只支持编辑显示名/说明，不支持运行时增删。
 */
import { get, post } from './request'

export interface RoleInfo {
  roleCode: string
  roleName: string
  description: string
  builtin: boolean
  userCount: number
  permissions: string[]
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

export function listRoles(): Promise<RoleInfo[]> {
  return get<RoleInfo[]>('/v1/roles/list')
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

export function listPermissions(): Promise<PermissionInfo[]> {
  return get<PermissionInfo[]>('/v1/permissions/list')
}

export function updatePermission(payload: PermissionUpdatePayload): Promise<PermissionInfo> {
  return post<PermissionInfo>('/v1/permissions/update', payload)
}
