/**
 * 站内通知 · 前端契约
 * ------------------------------------------------------------------
 * 与桌面客户端共用同一套接口：管理端看「我的通知」，客户端按 clientId 增量拉取。
 * 已读按读者独立（sub / clientId），因此同一账号在两端的未读数互不影响。
 */
import { get, post } from './request'
import type { PageResult } from '@/types/api'

export interface NoticeItem {
  id: number
  title: string
  content: string
  category: string
  categoryLabel?: string
  level: 'INFO' | 'SUCCESS' | 'WARN' | 'ERROR'
  targetType: 'ALL' | 'USER' | 'CLIENT'
  targetKey?: string
  linkPath?: string
  clientAction?: string
  bizType?: string
  bizId?: string
  publisherName?: string
  createTime?: string
  expireTime?: string
  read?: boolean
  readCount?: number
  /** 已读的管控端账号数（人） */
  readCountConsole?: number
  /** 已读的桌面客户端台数（设备） */
  readCountClient?: number
}

export interface NoticeCreatePayload {
  title: string
  content: string
  category?: string
  level?: string
  targetType?: 'ALL' | 'USER' | 'CLIENT'
  targetKey?: string
  linkPath?: string
  clientAction?: string
  expireDays?: number
}

/** 我的通知（管控端）。 */
export function listMyNotices(params: {
  onlyUnread?: boolean
  page?: number
  size?: number
}): Promise<PageResult<NoticeItem>> {
  return get<PageResult<NoticeItem>>('/v1/notice/mine', { params })
}

export function getUnreadNoticeCount(): Promise<number> {
  return get<number>('/v1/notice/unread-count')
}

export function markNoticeRead(id: number): Promise<void> {
  return post<void>(`/v1/notice/read/${id}`)
}

export function markAllNoticesRead(): Promise<number> {
  return post<number>('/v1/notice/read-all')
}

/** 管理端：全量公告列表（含已读数）。 */
export function listNotices(params: {
  keyword?: string
  category?: string
  page?: number
  size?: number
}): Promise<PageResult<NoticeItem>> {
  return post<PageResult<NoticeItem>>('/v1/notice/list', params)
}

export function createNotice(payload: NoticeCreatePayload): Promise<NoticeItem> {
  return post<NoticeItem>('/v1/notice/create', payload)
}

export function deleteNotice(id: number): Promise<void> {
  return post<void>(`/v1/notice/delete/${id}`)
}

/** 通知类目中文名（后端已给 categoryLabel，这里只兜底旧数据）。 */
export const NOTICE_CATEGORY_LABELS: Record<string, string> = {
  SYSTEM: '系统公告',
  COMPAT: '版本修正',
  PERMISSION: '权限变更',
  ACCOUNT: '账号状态',
  FEEDBACK: '用户反馈',
  RELEASE: '发版通知',
}
