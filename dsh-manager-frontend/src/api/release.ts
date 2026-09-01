/**
 * 版本情况接口（/api/v1/client/release）。
 *
 * 统一使用 POST，操作类型体现在 URL 路径上（list/latest/detail/create/update/publish/offline/delete）。
 * 后端返回 Markdown 原文 + 结构化分节 + 净化 HTML，前端渲染为格式化内容。
 */
import { post } from './request'
import type {
  PageResult,
  ReleaseNote,
  ReleaseQueryParams,
  ReleaseSavePayload,
} from '@/types/api'

/** 版本列表（分页，按版本号倒序；includeDraft=true 可见草稿/已下线） */
export function listReleases(params: ReleaseQueryParams): Promise<PageResult<ReleaseNote>> {
  return post<PageResult<ReleaseNote>>('/v1/client/release/list', params)
}

/** 最新版本（用于新版本红点检测；无已发布版本时返回 null） */
export function getLatestRelease(): Promise<ReleaseNote | null> {
  return post<ReleaseNote | null>('/v1/client/release/latest')
}

/** 版本详情 */
export function getRelease(id: number): Promise<ReleaseNote> {
  return post<ReleaseNote>(`/v1/client/release/detail/${id}`)
}

/** 新增版本 */
export function createRelease(payload: ReleaseSavePayload): Promise<ReleaseNote> {
  return post<ReleaseNote>('/v1/client/release/create', payload)
}

/** 编辑版本 */
export function updateRelease(id: number, payload: ReleaseSavePayload): Promise<ReleaseNote> {
  return post<ReleaseNote>(`/v1/client/release/update/${id}`, payload)
}

/** 发布版本（幂等） */
export function publishRelease(id: number): Promise<ReleaseNote> {
  return post<ReleaseNote>(`/v1/client/release/publish/${id}`)
}

/** 下线版本 */
export function offlineRelease(id: number): Promise<ReleaseNote> {
  return post<ReleaseNote>(`/v1/client/release/offline/${id}`)
}

/** 删除版本（逻辑删除） */
export function deleteRelease(id: number): Promise<void> {
  return post<void>(`/v1/client/release/delete/${id}`)
}
