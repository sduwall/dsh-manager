/**
 * 全局搜索 · 前端契约：按模块权限裁剪，未授权模块不会出现在结果里。
 */
import { get } from './request'

export interface SearchItem {
  id: string
  title: string
  subtitle?: string
  path: string
}

export interface SearchGroup {
  key: string
  label: string
  items: SearchItem[]
}

export interface SearchResult {
  groups: SearchGroup[]
}

export function globalSearch(keyword: string): Promise<SearchResult> {
  return get<SearchResult>('/v1/search', { params: { q: keyword } })
}
