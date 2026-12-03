/**
 * 用户管理接口（/api/v1/users）与匿名注册（/api/v1/auth/register）。
 *
 * 服务端按 permissions claim 鉴权：列表需 user:list，查他人需 user:read:any，
 * 删除需 user:delete，普通用户只能访问 me 与自己的 detail/update。
 */
import { get, post } from './request'
import type { PageResult } from '@/types/api'

export interface UserInfo {
  sub: string
  username: string
  displayName: string
  email: string
  enabled: boolean
  roles: string[]
  permissions: string[]
  createTime: string
  updateTime: string
}

export interface UserQueryParams {
  page?: number
  size?: number
  /** 登录名前缀匹配 */
  keyword?: string
  roleCode?: string
  enabled?: boolean
}

export interface UserUpdatePayload {
  displayName?: string
  email?: string
  password?: string
  /** 仅 user:update:any 可提交 */
  roleCodes?: string[]
  enabled?: boolean
}

export interface RegisterPayload {
  username: string
  password: string
  displayName?: string
  email?: string
}

export function listUsers(params: UserQueryParams): Promise<PageResult<UserInfo>> {
  return post<PageResult<UserInfo>>('/v1/users/list', params)
}

export function getMe(): Promise<UserInfo> {
  return get<UserInfo>('/v1/users/me')
}

export function getUser(sub: string): Promise<UserInfo> {
  return get<UserInfo>(`/v1/users/detail/${encodeURIComponent(sub)}`)
}

export function updateUser(sub: string, payload: UserUpdatePayload): Promise<UserInfo> {
  return post<UserInfo>(`/v1/users/update/${encodeURIComponent(sub)}`, payload)
}

export function deleteUser(sub: string): Promise<void> {
  return post<void>(`/v1/users/delete/${encodeURIComponent(sub)}`)
}

/** 批量启用/停用：后端逐个走单人更新，最后一个管理员保护等约束照旧生效。 */
export function batchSetUserStatus(subs: string[], enabled: boolean): Promise<number> {
  return post<number>('/v1/users/batch-status', { subs, enabled })
}

/** 批量追加角色（不清空原有角色）。 */
export function batchGrantUserRoles(subs: string[], roles: string[]): Promise<number> {
  return post<number>('/v1/users/batch-roles', { subs, roles })
}

/** 管理页角色下拉（需 user:list 或 user:update:any） */
export function listAssignableRoles(): Promise<string[]> {
  return get<string[]>('/v1/users/roles')
}

/** 匿名自助注册：恒授予 USER 角色，不允许指定角色 */
export function registerUser(payload: RegisterPayload): Promise<UserInfo> {
  return post<UserInfo>('/v1/auth/register', payload)
}
