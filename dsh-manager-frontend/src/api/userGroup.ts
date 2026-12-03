/**
 * 人员分组接口（/api/v1/user-groups）。
 *
 * 分组只是「批量操作的选取单位」：查看需 user:list，维护需 user:update:any，
 * 进组本身不授予任何权限。
 */
import { get, post } from './request'

export interface UserGroupInfo {
  id: number
  groupCode: string
  groupName: string
  description: string
  sortOrder: number
  memberCount: number
  createTime: string
}

export interface UserGroupSavePayload {
  groupCode: string
  groupName: string
  description?: string
  sortOrder?: number
}

export function listUserGroups(): Promise<UserGroupInfo[]> {
  return get<UserGroupInfo[]>('/v1/user-groups')
}

export function createUserGroup(payload: UserGroupSavePayload): Promise<UserGroupInfo> {
  return post<UserGroupInfo>('/v1/user-groups/create', payload)
}

export function updateUserGroup(id: number, payload: UserGroupSavePayload): Promise<UserGroupInfo> {
  return post<UserGroupInfo>(`/v1/user-groups/update/${id}`, payload)
}

export function deleteUserGroup(id: number): Promise<void> {
  return post<void>(`/v1/user-groups/delete/${id}`)
}

export function listGroupMembers(id: number): Promise<string[]> {
  return get<string[]>(`/v1/user-groups/${id}/members`)
}

export function setGroupMembers(id: number, subs: string[]): Promise<number> {
  return post<number>(`/v1/user-groups/${id}/members`, { subs })
}
